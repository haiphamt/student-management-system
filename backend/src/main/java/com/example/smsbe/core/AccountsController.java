package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.AccountUsername;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1")
public class AccountsController {
    private static final String ACCOUNTS = """
            SELECT u.id,u.username,u.display_name,u.student_id,u.is_active,r.code AS role
            FROM app_user u JOIN app_role r ON r.id=u.role_id
            """;
    private static final RowMapper<Account> ACCOUNT = (r, n) -> new Account(r.getInt("id"), r.getString("username"),
            r.getString("display_name"), r.getString("role"), r.getObject("student_id", Integer.class), r.getBoolean("is_active"));

    record Account(int id, String username, String displayName, String role, Integer studentId, boolean active) {}
    record LoginDetails(String username, String passwordHash) {}
    record SaveAccount(String username, String displayName, String role, Integer studentId, Boolean active, String password) {}
    record Role(int id, String code, String name, List<String> permissions) {}
    record Permission(String code, String name) {}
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
        if (actor.id() == id && (Boolean.FALSE.equals(body.active()) || !actor.role().equals(body.role()))) {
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
        String roleCode=required(body.role(),32,"Nhóm quyền");
        int roleId=one(db,"SELECT id FROM app_role WHERE code=?",(r,n)->r.getInt(1),"nhóm quyền",roleCode);
        Integer studentId=body.studentId();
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
            if (changePassword) db.update("UPDATE app_user SET password_hash=? WHERE id=?",encoder.encode(supplied),id);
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

    @PutMapping("/roles/{roleCode}/permissions")
    @Transactional
    ResponseWrapper<Role> configure(@PathVariable String roleCode,@RequestBody SavePermissions body) {
        var actor=admin("ROLE_MANAGE");
        var role=one(db,"SELECT id,code,name FROM app_role WHERE code=? FOR UPDATE", (r,n)->new Role(r.getInt(1),r.getString(2),r.getString(3),List.of()),"nhóm quyền",roleCode);
        if (body.permissions()==null || body.permissions().stream().anyMatch(value -> value==null || value.isBlank())) {
            throw bad("Danh sách quyền không hợp lệ.");
        }
        var selection=new LinkedHashSet<>(body.permissions());
        if (Access.ADMIN.equals(role.code()) && !selection.containsAll(Set.of("USER_MANAGE","ROLE_MANAGE"))) {
            throw bad("Nhóm quản trị phải giữ quyền quản lý tài khoản và cấu hình quyền.");
        }
        if (Access.STUDENT.equals(role.code()) && !Set.of("SELF_VIEW").containsAll(selection)) {
            throw bad("Nhóm học sinh chỉ được cấp quyền xem hồ sơ và điểm cá nhân.");
        }
        if (actor.role().equals(role.code()) && !selection.contains("ROLE_MANAGE")) {
            throw bad("Bạn không thể bỏ quyền cấu hình quyền của chính nhóm đang đăng nhập.");
        }
        var ids=selection.stream().map(code->one(db,"SELECT id FROM permission WHERE code=?",(r,n)->r.getInt(1),"quyền "+code,code)).toList();
        db.update("DELETE FROM role_permission WHERE role_id=?",role.id());
        db.batchUpdate("INSERT INTO role_permission(role_id,permission_id) VALUES(?,?)",
                ids.stream().map(permissionId -> new Object[]{role.id(),permissionId}).toList());
        return data(readPermissions(role));
    }

    private Role readPermissions(Role role) {
        return new Role(role.id(),role.code(),role.name(),db.queryForList("""
                SELECT p.code FROM permission p JOIN role_permission rp ON p.id=rp.permission_id
                WHERE rp.role_id=? ORDER BY p.code
                """,String.class,role.id()));
    }

    private Access.Actor admin(String permission) {
        var actor=access.require(permission);
        if (!Access.ADMIN.equals(actor.role())) throw Access.forbidden();
        return actor;
    }
}
