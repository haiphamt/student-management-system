package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.AccountUsername;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.text.Normalizer;
import java.util.Set;
import java.util.regex.Pattern;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1")
public class AccountsController {
    private static final Pattern ROLE_CODE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
    private static final String ACCOUNTS = """
            SELECT u.id,u.username,u.display_name,u.student_id,u.is_active,r.code AS role
            FROM app_user u JOIN app_role r ON r.id=u.role_id
            """;
    private static final RowMapper<Account> ACCOUNT = (r, n) -> {
        Integer studentId=r.getObject("student_id", Integer.class);
        String studentCode=studentId==null?null:StudentCode.display(studentId);
        return new Account(r.getInt("id"),r.getString("username"),r.getString("display_name"),r.getString("role"),
                studentId,r.getBoolean("is_active"),studentCode);
    };

    record Account(int id, String username, String displayName, String role, Integer studentId, boolean active, String studentCode) {}
    record LoginDetails(String username, String passwordHash) {}
    record SaveAccount(String username, String displayName, String role, Integer studentId, Boolean active, String password, String studentCode) {}
    record Role(int id, String code, String name, List<String> permissions) {}
    record Permission(String code, String name) {}
    record CreateRole(String code, String name, List<String> permissions) {}
    record EditRole(String name, List<String> permissions) {}
    record SavePermissions(List<String> permissions) {}

    private final JdbcTemplate db;
    private final Access access;
    private final PasswordEncoder encoder;

    public AccountsController(JdbcTemplate db, Access access, PasswordEncoder encoder) {
        this.db = db;
        this.access = access;
        this.encoder = encoder;
    }

    @GetMapping("/accounts")
    ResponseWrapper<List<Account>> accounts() {
        admin("USER_MANAGE");
        return data(db.query(ACCOUNTS + " ORDER BY u.id", ACCOUNT));
    }

    @PostMapping("/accounts")
    @Transactional
    ResponseWrapper<Account> create(@RequestBody SaveAccount body) {
        admin("USER_MANAGE");
        return data(save(null, body));
    }

    @PutMapping("/accounts/{id}")
    @Transactional
    ResponseWrapper<Account> edit(@PathVariable int id, @RequestBody SaveAccount body) {
        var actor = admin("USER_MANAGE");
        if (actor.id() == id && (Boolean.FALSE.equals(body.active()) || !actor.role().equals(roleCode(body.role())))) {
            throw bad("Bạn không thể tự vô hiệu hóa hoặc đổi nhóm quyền của tài khoản đang đăng nhập.");
        }
        return data(save(id, body));
    }

    private Account save(Integer id, SaveAccount body) {
        String requestedUsername=required(body.username(),100,"Tên đăng nhập");
        LoginDetails existing=id==null ? null : one(db,
                "SELECT username,password_hash FROM app_user WHERE id=? FOR UPDATE",
                (rs,index)->new LoginDetails(rs.getString(1),rs.getString(2)),"tài khoản",id);
        String username=existing!=null && existing.username().equals(requestedUsername)
                ? existing.username() : AccountUsername.normalize(requestedUsername);
        if ((existing==null || !username.equals(existing.username())) && !AccountUsername.isValid(username)) {
            throw bad(AccountUsername.FORMAT_MESSAGE);
        }
        String displayName=required(body.displayName(),255,"Họ tên");
        if ((existing==null || !username.equals(existing.username())) &&
                !db.queryForList("SELECT id FROM app_user WHERE username=?", Integer.class,username).isEmpty()) {
            throw conflict("Tên đăng nhập đã được sử dụng.");
        }
        String roleCode=roleCode(body.role());
        int roleId=one(db,"SELECT id FROM app_role WHERE code=? FOR SHARE",(r,n)->r.getInt(1),"nhóm quyền",roleCode);
        Integer studentId=body.studentId();
        if (body.studentCode()!=null && !body.studentCode().isBlank()) {
            if (!Access.STUDENT.equals(roleCode)) throw bad("Mã học sinh chỉ áp dụng cho tài khoản học sinh.");
            Integer matchedId=StudentCode.resolve(db,required(body.studentCode(),100,"Mã học sinh"));
            if (matchedId==null) throw bad("Không tìm thấy mã học sinh.");
            if (studentId!=null && !studentId.equals(matchedId)) throw bad("Mã học sinh và mã hồ sơ không khớp.");
            studentId=matchedId;
        }
        if ((studentId != null) != Access.STUDENT.equals(roleCode)) throw bad("Tài khoản học sinh phải gắn đúng một hồ sơ học sinh.");
        if (studentId != null) one(db,"SELECT id FROM student WHERE id=? AND deleted_at IS NULL",(r,n)->r.getInt(1),"học sinh",studentId);
        String supplied=body.password();
        boolean changePassword=supplied!=null && !supplied.isBlank();
        if ((id == null && !changePassword) || (changePassword && (supplied.length()<8 || supplied.getBytes(StandardCharsets.UTF_8).length>72))) {
            throw bad("Mật khẩu phải có tối thiểu 8 ký tự và tối đa 72 byte.");
        }
        boolean active=!Boolean.FALSE.equals(body.active());
        if (id == null) {
            id=insert(db,"INSERT INTO app_user (role_id,student_id,display_name,username,password_hash,is_active) VALUES (?,?,?,?,?,?)",
                    roleId,studentId,displayName,username,encoder.encode(supplied),active);
        } else {
            if (active && Access.UNCONFIGURED_PASSWORD.equals(existing.passwordHash()) && !changePassword) {
                throw bad("Đặt mật khẩu riêng trước khi kích hoạt tài khoản đã nhập từ Excel.");
            }
            db.update("UPDATE app_user SET role_id=?,student_id=?,display_name=?,username=?,is_active=? WHERE id=?",
                    roleId,studentId,displayName,username,active,id);
            if (!Access.TEACHER.equals(roleCode)) {
                db.update("UPDATE teaching_assignment SET is_active=FALSE WHERE teacher_user_id=? AND is_active=TRUE",id);
            }
            if (changePassword) db.update("UPDATE app_user SET password_hash=?,must_change_password=FALSE WHERE id=?",encoder.encode(supplied),id);
        }
        return one(db,ACCOUNTS+" WHERE u.id=?",ACCOUNT,"tài khoản",id);
    }

    @GetMapping("/roles")
    ResponseWrapper<List<Role>> roles() {
        var actor=access.requireAny("ROLE_MANAGE","USER_MANAGE");
        if (!Access.ADMIN.equals(actor.role())) throw Access.forbidden();
        return data(db.query("SELECT id,code,name FROM app_role ORDER BY id",(r,n)->
                new Role(r.getInt("id"),r.getString("code"),r.getString("name"),List.of())).stream().map(this::readPermissions).toList());
    }

    @GetMapping("/roles/permissions")
    ResponseWrapper<List<Permission>> permissionList() {
        admin("ROLE_MANAGE");
        return data(db.query("SELECT code,name FROM permission ORDER BY code",(r,n)->new Permission(r.getString(1),r.getString(2))));
    }

    @PostMapping("/roles")
    @Transactional
    ResponseWrapper<Role> createRole(@RequestBody CreateRole body) {
        admin("ROLE_MANAGE");
        String code=body.code()==null || body.code().isBlank()
                ? "VT_"+UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase(Locale.ROOT)
                : roleCode(body.code());
        String name=uniqueRoleName(body.name(),null);
        List<Integer> permissionIds=permissionIds(code,body.permissions());
        int id;
        try {
            id=insert(db,"INSERT INTO app_role(code,name) VALUES (?,?)",code,name);
        } catch (DuplicateKeyException error) {
            throw conflict("Mã nhóm quyền đã được sử dụng.");
        }
        return data(savePermissions(new Role(id,code,name,List.of()),permissionIds));
    }

    @PutMapping("/roles/{roleCode}")
    @Transactional
    ResponseWrapper<Role> editRole(@PathVariable String roleCode,@RequestBody EditRole body) {
        admin("ROLE_MANAGE");
        String name=uniqueRoleName(body.name(),roleCode(roleCode));
        Role role=lockedRole(roleCode);
        List<Integer> permissionIds=permissionIds(role.code(),body.permissions());
        db.update("UPDATE app_role SET name=? WHERE id=?",name,role.id());
        return data(savePermissions(new Role(role.id(),role.code(),name,List.of()),permissionIds));
    }

    @PutMapping("/roles/{roleCode}/permissions")
    @Transactional
    ResponseWrapper<Role> configure(@PathVariable String roleCode,@RequestBody SavePermissions body) {
        admin("ROLE_MANAGE");
        Role role=lockedRole(roleCode);
        return data(savePermissions(role,permissionIds(role.code(),body.permissions())));
    }

    private static final Set<String> BUILT_IN_ROLES=Set.of(Access.ADMIN,Access.TEACHER,
            Access.ACADEMIC_STAFF,Access.STUDENT,"SCHOOL_LEADERSHIP");

    @DeleteMapping("/roles/{code}")
    @Transactional
    ResponseWrapper<Void> deleteRole(@PathVariable String code) {
        admin("ROLE_MANAGE");
        Role role=lockedRole(code);
        if (BUILT_IN_ROLES.contains(role.code())) throw conflict("Không thể xóa vai trò hệ thống.");
        if (!integers(db,"SELECT id FROM app_user WHERE role_id=? LIMIT 1 FOR UPDATE",role.id()).isEmpty()) {
            throw conflict("Vai trò này đang gắn với tài khoản. Hãy đổi vai trò của các tài khoản đó trước khi xóa.");
        }
        db.update("DELETE FROM role_permission WHERE role_id=?",role.id());
        db.update("DELETE FROM app_role WHERE id=?",role.id());
        return data(null);
    }

    static String normalizeRoleName(String raw) {
        return Normalizer.normalize(required(raw,100,"Tên vai trò"),Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+"," ").trim();
    }

    private String uniqueRoleName(String raw, String editing) {
        String name=normalizeRoleName(raw);
        if (name.isEmpty()) throw bad("Nhập tên vai trò.");
        // Serialize name changes using the small role catalog, including the permanent system rows.
        var duplicates=db.query("SELECT code,name FROM app_role ORDER BY id FOR UPDATE",
                (rs,i)->!rs.getString(1).equals(editing) && normalizeRoleName(rs.getString(2)).equalsIgnoreCase(name));
        if (duplicates.contains(true)) throw conflict("Tên vai trò đã tồn tại. Vui lòng chọn tên khác.");
        return name;
    }

    private Role lockedRole(String code) {
        return one(db,"SELECT id,code,name FROM app_role WHERE code=? FOR UPDATE",
                (rs,row)->new Role(rs.getInt(1),rs.getString(2),rs.getString(3),List.of()),"nhóm quyền",roleCode(code));
    }

    private List<Integer> permissionIds(String roleCode, List<String> permissions) {
        var catalog=new HashMap<String,Integer>();
        db.query("SELECT code,id FROM permission",rs->{catalog.put(rs.getString(1),rs.getInt(2));});
        if (permissions==null || permissions.stream().anyMatch(code -> code==null || !catalog.containsKey(code))) {
            throw bad("Danh sách quyền không hợp lệ.");
        }
        var selection=new LinkedHashSet<>(permissions);
        if (Access.ADMIN.equals(roleCode) && !selection.containsAll(Set.of("USER_MANAGE","ROLE_MANAGE"))) {
            throw bad("Nhóm quản trị phải giữ quyền quản lý tài khoản và cấu hình quyền.");
        }
        if (selection.stream().anyMatch(code -> !Access.canGrant(roleCode,code))) {
            throw bad("Có quyền không phù hợp với phạm vi của nhóm đã chọn.");
        }
        return selection.stream().map(catalog::get).toList();
    }

    private Role savePermissions(Role role, List<Integer> permissionIds) {
        db.update("DELETE FROM role_permission WHERE role_id=?",role.id());
        db.batchUpdate("INSERT INTO role_permission(role_id,permission_id) VALUES(?,?)",
                permissionIds.stream().map(id -> new Object[]{role.id(),id}).toList());
        return readPermissions(role);
    }

    private Role readPermissions(Role role) {
        var permissions=db.queryForList("""
                SELECT p.code FROM permission p JOIN role_permission rp ON p.id=rp.permission_id
                WHERE rp.role_id=? ORDER BY p.code
                """,String.class,role.id()).stream().filter(code -> Access.canGrant(role.code(),code)).toList();
        return new Role(role.id(),role.code(),role.name(),permissions);
    }

    private static String roleCode(String value) {
        String code=required(value,32,"Mã nhóm quyền");
        if (!ROLE_CODE.matcher(code).matches()) {
            throw bad("Mã nhóm quyền bắt đầu bằng chữ cái, chỉ gồm chữ cái tiếng Anh, chữ số và dấu gạch dưới.");
        }
        return code.toUpperCase(Locale.ROOT);
    }

    private Access.Actor admin(String permission) {
        var actor=access.require(permission);
        if (!Access.ADMIN.equals(actor.role())) throw Access.forbidden();
        return actor;
    }
}
