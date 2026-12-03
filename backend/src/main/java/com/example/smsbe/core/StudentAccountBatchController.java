package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.AccountUsername;
import com.example.smsbe.importdata.StudentAccountWorkbook;
import com.example.smsbe.importdata.StudentAccountWorkbook.Credential;
import com.example.smsbe.importdata.StudentAccountWorkbook.RosterStudent;
import com.example.smsbe.importdata.StudentAccountWorkbook.RowIssue;
import com.example.smsbe.response.ResponseWrapper;
import jakarta.annotation.PreDestroy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/accounts/student-batch")
public class StudentAccountBatchController {
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final SecureRandom RANDOM = new SecureRandom();

    record Year(int id, String year, boolean current) {}
    record Semester(int id, int schoolYearId, int term, String status) {}
    record SchoolClass(int id, int semesterId, int grade, String name) {}
    record Options(List<Year> years, List<Semester> semesters, List<SchoolClass> classes) {}
    record RosterRow(int studentId, int classTermId, String code, String name, LocalDate dob, int grade,
                     String className, String username, String status, Integer excelRow) {
        @Override
        public String code() {
            return StudentCode.display(studentId);
        }

        RosterStudent workbookStudent() {
            return new RosterStudent(studentId, code, name, dob, className);
        }

        RosterRow atExcelRow(int row) {
            return new RosterRow(studentId, classTermId, code, name, dob, grade, className, username, status, row);
        }

        boolean eligible() {
            return "READY".equals(status) || "PENDING".equals(status);
        }
    }
    record Preview(List<RosterRow> rows, List<RowIssue> issues) {}
    record Selection(int studentId, int classTermId) {}
    record Batch(int semesterId, List<Selection> students) {}
    private record WorkbookTerm(String year, int term) {}
    private record TemporaryPassword(String value, String hash) {}

    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate namedDb;
    private final Access access;
    private final PasswordEncoder encoder;
    private final TransactionTemplate issuanceTransaction;
    private final ExecutorService passwordWorkers = Executors.newFixedThreadPool(4);

    public StudentAccountBatchController(JdbcTemplate db, Access access, PasswordEncoder encoder,
                                         PlatformTransactionManager transactionManager) {
        this.db = db;
        this.namedDb = new NamedParameterJdbcTemplate(db);
        this.access = access;
        this.encoder = encoder;
        this.issuanceTransaction = new TransactionTemplate(transactionManager);
        issuanceTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @PreDestroy
    void stopPasswordWorkers() {
        passwordWorkers.shutdown();
    }

    @GetMapping("/options")
    ResponseWrapper<Options> options() {
        requireAdmin();
        return data(new Options(
                db.query("SELECT id,year,is_current FROM school_year ORDER BY year DESC",
                        (r, n) -> new Year(r.getInt(1), r.getString(2), r.getBoolean(3))),
                db.query("SELECT id,school_year_id,term+1,status FROM semester ORDER BY school_year_id DESC,term",
                        (r, n) -> new Semester(r.getInt(1), r.getInt(2), r.getInt(3), r.getString(4))),
                db.query("""
                        SELECT c.id,c.semester_id,g.grade,c.name FROM class_term c JOIN grade g ON g.id=c.grade_id
                        ORDER BY g.grade,c.name,c.id
                        """, (r, n) -> new SchoolClass(r.getInt(1), r.getInt(2), r.getInt(3), r.getString(4)))));
    }

    @GetMapping("/preview")
    ResponseWrapper<Preview> preview(@RequestParam int semesterId, @RequestParam(required = false) Integer grade,
                                     @RequestParam(required = false) Integer classTermId) {
        workbookTerm(semesterId);
        List<RosterRow> rows = roster(semesterId).stream()
                .filter(row -> grade == null || row.grade() == grade)
                .filter(row -> classTermId == null || row.classTermId() == classTermId)
                .toList();
        return data(new Preview(rows, List.of()));
    }

    @PostMapping(value = "/excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<Preview> excel(@RequestParam int semesterId, @RequestParam MultipartFile file) {
        WorkbookTerm term = workbookTerm(semesterId);
        List<RosterRow> rows = roster(semesterId);
        var selection = StudentAccountWorkbook.match(file, rows.stream()
                .map(RosterRow::workbookStudent)
                .toList(), term.year(), term.term());
        Map<Integer, RosterRow> byStudent = new HashMap<>();
        rows.forEach(row -> byStudent.putIfAbsent(row.studentId(), row));
        var selected = selection.matches().stream()
                .map(match -> byStudent.get(match.studentId()).atExcelRow(match.row())).toList();
        return data(new Preview(selected, selection.issues()));
    }

    @GetMapping("/template")
    ResponseEntity<byte[]> template() {
        requireAdmin();
        return workbook("Mau_cap_tai_khoan_hoc_sinh.xlsx").body(StudentAccountWorkbook.template());
    }

    @PostMapping("/issue")
    ResponseEntity<byte[]> issue(@RequestBody Batch batch) {
        requireAdmin();
        if (batch.students() == null || batch.students().isEmpty()) throw bad("Chọn học sinh cần cấp tài khoản.");
        Set<Integer> studentIds = new HashSet<>();
        for (Selection selection : batch.students()) {
            if (selection == null || selection.studentId() <= 0 || selection.classTermId() <= 0
                    || !studentIds.add(selection.studentId())) throw bad("Danh sách học sinh đã chọn không hợp lệ hoặc có mã trùng.");
        }

        one(db, "SELECT id FROM semester WHERE id=?", (r, n) -> r.getInt(1), "học kỳ", batch.semesterId());
        Map<Selection, RosterRow> initialRoster = rosterBySelection(batch.semesterId());
        List<Selection> eligible = batch.students().stream()
                .filter(selection -> initialRoster.containsKey(selection) && initialRoster.get(selection).eligible())
                .toList();
        if (eligible.isEmpty()) throw noEligibleStudents();
        Map<Selection, TemporaryPassword> passwords = preparePasswords(eligible);
        return issuanceTransaction.execute(transaction -> persist(batch, passwords));
    }

    private Map<Selection, TemporaryPassword> preparePasswords(List<Selection> eligible) {
        List<Callable<TemporaryPassword>> tasks = new ArrayList<>(eligible.size());
        for (int i = 0; i < eligible.size(); i++) {
            tasks.add(() -> {
                String password = temporaryPassword();
                return new TemporaryPassword(password, encoder.encode(password));
            });
        }
        try {
            var hashes = passwordWorkers.invokeAll(tasks);
            Map<Selection, TemporaryPassword> passwords = new HashMap<>();
            for (int i = 0; i < eligible.size(); i++) passwords.put(eligible.get(i), hashes.get(i).get());
            return passwords;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Việc cấp tài khoản bị gián đoạn. Hãy thử lại.", interrupted);
        } catch (ExecutionException failed) {
            throw new IllegalStateException("Không thể chuẩn bị mật khẩu tạm.", failed.getCause());
        }
    }

    private ResponseEntity<byte[]> persist(Batch batch, Map<Selection, TemporaryPassword> passwords) {
        // Serialize student-account batches and share the semester lock used by roster writes.
        int roleId = one(db, "SELECT id FROM app_role WHERE code=? FOR UPDATE", (r, n) -> r.getInt(1), "vai trò học sinh", Access.STUDENT);
        one(db, "SELECT id FROM semester WHERE id=? FOR UPDATE", (r, n) -> r.getInt(1), "học kỳ", batch.semesterId());
        List<Integer> preparedIds = passwords.keySet().stream().map(Selection::studentId).sorted().toList();
        Set<Integer> activeStudents = new HashSet<>(namedDb.queryForList("""
                SELECT id FROM student WHERE id IN (:ids) AND deleted_at IS NULL AND status='ACTIVE'
                ORDER BY id FOR UPDATE
                """, Map.of("ids", preparedIds), Integer.class));
        Map<Selection, RosterRow> currentRoster = rosterBySelection(batch.semesterId());
        Set<String> occupied = new HashSet<>();
        db.queryForList("SELECT username FROM app_user", String.class)
                .forEach(value -> occupied.add(AccountUsername.normalize(value)));
        List<Credential> credentials = new ArrayList<>();
        List<Object[]> inserts = new ArrayList<>();
        int activated = 0;
        for (Selection selected : batch.students()) {
            RosterRow row = currentRoster.get(selected);
            TemporaryPassword password = passwords.get(selected);
            if (password == null || row == null || !row.eligible() || !activeStudents.contains(row.studentId())) continue;
            String username = row.username();
            if ("READY".equals(row.status())) {
                username = AccountUsername.allocate(row.name(), row.studentId(), occupied);
                inserts.add(new Object[]{roleId, row.studentId(), row.name(), username, password.hash()});
            } else {
                int changed = db.update("""
                        UPDATE app_user SET password_hash=?,is_active=TRUE,must_change_password=TRUE
                        WHERE student_id=? AND role_id=? AND username=? AND is_active=FALSE AND password_hash=?
                        """, password.hash(), row.studentId(), roleId, username, Access.UNCONFIGURED_PASSWORD);
                if (changed == 0) continue;
                activated++;
            }
            credentials.add(new Credential(row.code(), row.name(), row.className(), username, password.value()));
        }
        if (credentials.isEmpty()) throw noEligibleStudents();
        if (!inserts.isEmpty()) {
            try {
                db.batchUpdate("""
                        INSERT INTO app_user(role_id,student_id,display_name,username,password_hash,is_active,must_change_password)
                        VALUES(?,?,?,?,?,TRUE,TRUE)
                        """, inserts);
            } catch (DuplicateKeyException collision) {
                throw conflict("Danh sách tài khoản vừa thay đổi. Hãy xem trước lại để tiếp tục.");
            }
        }

        int created = inserts.size();
        byte[] result = StudentAccountWorkbook.handoff(credentials);
        return workbook("Ban_giao_tai_khoan_hoc_sinh.xlsx")
                .header("X-Created", String.valueOf(created))
                .header("X-Activated", String.valueOf(activated))
                .header("X-Skipped", String.valueOf(batch.students().size() - created - activated))
                .body(result);
    }

    private static ResponseStatusException noEligibleStudents() {
        return conflict("Không còn học sinh đủ điều kiện. Hãy xem trước lại danh sách.");
    }

    private Map<Selection, RosterRow> rosterBySelection(int semesterId) {
        Map<Selection, RosterRow> bySelection = new HashMap<>();
        roster(semesterId).forEach(row -> bySelection.put(new Selection(row.studentId(), row.classTermId()), row));
        return bySelection;
    }

    private WorkbookTerm workbookTerm(int semesterId) {
        requireAdmin();
        return one(db, """
                SELECT y.year,s.term+1 FROM semester s JOIN school_year y ON y.id=s.school_year_id WHERE s.id=?
                """, (r, n) -> new WorkbookTerm(r.getString(1), r.getInt(2)), "học kỳ", semesterId);
    }

    private List<RosterRow> roster(int semesterId) {
        return db.query("""
                SELECT st.id,c.id class_id,st.source_code,st.name,st.dob,g.grade,c.name class_name,u.username,
                       CASE WHEN st.status <> 'ACTIVE' THEN 'INACTIVE'
                            WHEN u.id IS NULL THEN 'READY'
                            WHEN u.is_active THEN 'ACTIVE'
                            WHEN u.password_hash = ? THEN 'PENDING'
                            ELSE 'LOCKED' END account_status
                FROM class_term c JOIN grade g ON g.id=c.grade_id
                JOIN class_detail d ON d.class_term_id=c.id AND d.valid_to IS NULL
                JOIN student st ON st.id=d.student_id AND st.deleted_at IS NULL
                LEFT JOIN app_user u ON u.student_id=st.id
                WHERE c.semester_id=?
                ORDER BY g.grade,c.name,st.name,st.id
                """, (r, n) -> new RosterRow(r.getInt("id"), r.getInt("class_id"),
                r.getString("source_code"), r.getString("name"),
                r.getObject("dob", LocalDate.class), r.getInt("grade"), r.getString("class_name"),
                r.getString("username"), r.getString("account_status"), null), Access.UNCONFIGURED_PASSWORD, semesterId);
    }

    private void requireAdmin() {
        if (!Access.ADMIN.equals(access.require("USER_MANAGE").role())) throw Access.forbidden();
    }

    private static ResponseEntity.BodyBuilder workbook(String filename) {
        return ResponseEntity.ok().contentType(XLSX).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString());
    }

    private static String temporaryPassword() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
