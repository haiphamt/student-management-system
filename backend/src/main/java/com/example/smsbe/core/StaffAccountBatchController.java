package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.AccountUsername;
import com.example.smsbe.importdata.StaffAccountWorkbook;
import com.example.smsbe.importdata.StaffAccountWorkbook.Credential;
import com.example.smsbe.importdata.StaffAccountWorkbook.Entry;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/accounts/staff-batch")
public class StaffAccountBatchController {
    private static final Set<String> ROLES = Set.of(Access.TEACHER, Access.ACADEMIC_STAFF, "SCHOOL_LEADERSHIP");
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate namedDb;
    private final BatchIssuance issuance;

    public StaffAccountBatchController(JdbcTemplate db, BatchIssuance issuance) {
        this.db = db;
        this.namedDb = new NamedParameterJdbcTemplate(db);
        this.issuance = issuance;
    }

    enum Status { READY, PENDING, ACTIVE, LOCKED, OTHER_ROLE, MISMATCH, DUPLICATE, INVALID }
    record Candidate(int row, String name, String username, Status status, Integer pendingId) {
        boolean eligible() { return status == Status.READY || status == Status.PENDING; }
        Entry entry() { return new Entry(row, name, username); }
    }
    record Batch(String role, List<Candidate> rows) {}
    private record Role(int id, String name) {}
    private record Existing(int id, int roleId, String name, boolean active, boolean pending) {}

    @GetMapping("/template")
    ResponseEntity<byte[]> template() {
        issuance.requireAdmin();
        return BatchIssuance.workbook("Mau_tai_khoan_nhan_su.xlsx").body(StaffAccountWorkbook.template());
    }

    @PostMapping("/preview")
    ResponseWrapper<List<Candidate>> preview(@RequestParam String role, @RequestBody List<Entry> entries) {
        return data(check(role(role, false), entries, false));
    }

    @PostMapping(value = "/excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<List<Candidate>> excel(@RequestParam String role, @RequestParam MultipartFile file) {
        Role selected = role(role, false);
        return data(check(selected, StaffAccountWorkbook.read(file), false));
    }

    private Role role(String code, boolean lock) {
        issuance.requireAdmin();
        if (code == null || !ROLES.contains(code)) throw bad("Chọn vai trò nhân sự được phép cấp hàng loạt.");
        return one(db, "SELECT id,name FROM app_role WHERE code=?" + (lock ? " FOR UPDATE" : ""),
                (rs, index) -> new Role(rs.getInt(1), rs.getString(2)), "vai trò", code);
    }

    private static String normalizeName(String name) {
        return Normalizer.normalize(name.strip(), Normalizer.Form.NFC).replaceAll("(?U)\\s+", " ");
    }

    private List<Candidate> check(Role role, List<Entry> entries, boolean lock) {
        if (entries == null || entries.isEmpty() || entries.size() > StaffAccountWorkbook.MAX_ROWS) {
            throw bad("Nhập từ 1 đến " + StaffAccountWorkbook.MAX_ROWS + " người mỗi lần.");
        }
        var normalized = new ArrayList<Entry>();
        Map<String, Integer> counts = new HashMap<>();
        for (var entry : entries) {
            if (entry == null) throw bad("Dòng tài khoản trống.");
            String name = normalizeName(Objects.toString(entry.name(), ""));
            String username = AccountUsername.normalize(Objects.toString(entry.username(), ""));
            normalized.add(new Entry(entry.row(), name, username));
            counts.merge(username, 1, Integer::sum);
        }
        Map<String, Existing> existing = new HashMap<>();
        namedDb.query("""
                SELECT id,role_id,display_name,username,is_active,password_hash=:pending AS pending
                FROM app_user WHERE username IN (:names) ORDER BY id
                """ + (lock ? " FOR UPDATE" : ""),
                Map.of("pending", Access.UNCONFIGURED_PASSWORD, "names", counts.keySet()), rs -> {
                    existing.put(AccountUsername.normalize(rs.getString("username")),
                            new Existing(rs.getInt("id"), rs.getInt("role_id"), rs.getString("display_name"),
                                    rs.getBoolean("is_active"), rs.getBoolean("pending")));
                });
        return normalized.stream().map(entry -> {
            Existing account = existing.get(entry.username());
            Status status = classify(role, entry, account, counts.get(entry.username()));
            return new Candidate(entry.row(), entry.name(), entry.username(), status,
                    status == Status.PENDING ? account.id() : null);
        }).toList();
    }

    private static Status classify(Role role, Entry entry, Existing existing, int count) {
        if (entry.name().isBlank() || entry.name().length() > 255 || !AccountUsername.isValid(entry.username())) {
            return Status.INVALID;
        }
        if (count > 1) return Status.DUPLICATE;
        if (existing == null) return Status.READY;
        if (existing.roleId() != role.id()) return Status.OTHER_ROLE;
        if (existing.active()) return Status.ACTIVE;
        if (!existing.pending()) return Status.LOCKED;
        return normalizeName(existing.name()).equalsIgnoreCase(entry.name()) ? Status.PENDING : Status.MISMATCH;
    }

    @PostMapping("/issue")
    ResponseEntity<byte[]> issue(@RequestBody Batch batch) {
        Role selected = role(batch.role(), false);
        if (batch.rows() == null || batch.rows().stream().anyMatch(Objects::isNull)) throw bad("Chọn tài khoản cần cấp.");
        List<Entry> entries = batch.rows().stream().map(Candidate::entry).toList();
        var checked = check(selected, entries, false);
        var requested = Set.copyOf(batch.rows());
        var eligible = checked.stream()
                .filter(Candidate::eligible).filter(requested::contains).toList();
        if (eligible.isEmpty()) throw stale();
        var passwords = issuance.preparePasswords(eligible);
        return issuance.save(() -> {
            Role current = role(batch.role(), true);
            if (!current.equals(selected)) throw stale();
            var credentials = new ArrayList<Credential>();
            var inserts = new ArrayList<Object[]>();
            int activated = 0;
            // Recheck the selected identities under lock. Never turn a new account into an activation.
            for (var item : check(current, entries, true)) {
                var password = passwords.get(item);
                if (password == null) continue;
                if (item.status() == Status.READY) {
                    inserts.add(new Object[]{current.id(), item.name(), item.username(), password.hash()});
                } else {
                    int changed = db.update("""
                            UPDATE app_user SET password_hash=?, is_active=TRUE, must_change_password=TRUE
                            WHERE id=? AND role_id=? AND student_id IS NULL AND username=?
                              AND is_active=FALSE AND password_hash=?
                            """, password.hash(), item.pendingId(), current.id(), item.username(), Access.UNCONFIGURED_PASSWORD);
                    if (changed == 0) continue;
                    activated++;
                }
                credentials.add(new Credential(item.name(), item.username(), password.value()));
            }
            if (credentials.isEmpty()) throw stale();
            if (!inserts.isEmpty()) {
                try {
                    db.batchUpdate("""
                            INSERT INTO app_user(role_id,display_name,username,password_hash,is_active,must_change_password)
                            VALUES(?,?,?,?,TRUE,TRUE)
                            """, inserts);
                } catch (DuplicateKeyException duplicate) {
                    throw stale();
                }
            }
            return BatchIssuance.workbook("Tai_khoan_" + batch.role() + ".xlsx")
                    .header("X-Created", String.valueOf(inserts.size()))
                    .header("X-Activated", String.valueOf(activated))
                    .header("X-Skipped", String.valueOf(entries.size() - credentials.size()))
                    .body(StaffAccountWorkbook.handoff(current.name(), credentials));
        });
    }

    private static ResponseStatusException stale() {
        return conflict("Danh sách tài khoản đã thay đổi. Hãy xem trước lại.");
    }
}
