package com.example.smsbe.access;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

@Component
public class Access {
    public static final String ADMIN = "ADMIN";
    public static final String ACADEMIC_STAFF = "ACADEMIC_STAFF";
    public static final String TEACHER = "TEACHER";
    public static final String STUDENT = "STUDENT";
    public static final String UNCONFIGURED_PASSWORD = "!UNCONFIGURED";

    public record Actor(int id, String username, String displayName, String role, Integer studentId,
                        Set<String> permissions) {}

    record Credentials(Actor actor, int roleId, String passwordHash) {}

    private final JdbcTemplate db;

    public Access(JdbcTemplate db) {
        this.db = db;
    }

    Optional<Credentials> credentials(String username) {
        return db.query("""
                SELECT u.id, u.username, u.display_name, u.student_id, u.role_id, u.password_hash, r.code
                FROM app_user u JOIN app_role r ON r.id = u.role_id
                WHERE u.username = ? AND u.is_active = TRUE
                """, (rs, index) -> new Credentials(new Actor(rs.getInt("id"), rs.getString("username"),
                        rs.getString("display_name"), rs.getString("code"), rs.getObject("student_id", Integer.class),
                        Set.of()), rs.getInt("role_id"), rs.getString("password_hash")), username).stream().findFirst();
    }

    Actor permissions(Credentials user) {
        Actor a = user.actor();
        Set<String> rules = new LinkedHashSet<>(db.queryForList("""
                SELECT p.code FROM permission p JOIN role_permission rp ON p.id = rp.permission_id
                WHERE rp.role_id = ? ORDER BY p.code
                """, String.class, user.roleId()));
        if (STUDENT.equals(a.role())) rules.retainAll(Set.of("SELF_VIEW"));
        return new Actor(a.id(), a.username(), a.displayName(), a.role(), a.studentId(), Set.copyOf(rules));
    }

    public Actor current() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Actor actor) {
            return actor;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
    }

    public Actor require(String permission) {
        Actor actor = current();
        if (!actor.permissions().contains(permission)) {
            throw forbidden();
        }
        return actor;
    }

    public Actor requireAny(String... permissions) {
        Actor actor = current();
        for (String permission : permissions) {
            if (actor.permissions().contains(permission)) return actor;
        }
        throw forbidden();
    }

    public Actor requireStaff(String permission) {
        Actor actor=require(permission);
        if (!ADMIN.equals(actor.role()) && !ACADEMIC_STAFF.equals(actor.role())) throw forbidden();
        return actor;
    }

    public void requireTeaching(Actor actor, int classTermId, int semesterSubjectId) {
        if (TEACHER.equals(actor.role()) && db.queryForObject("""
                SELECT COUNT(*) FROM teaching_assignment WHERE teacher_user_id = ?
                AND class_term_id = ? AND semester_subject_id = ? AND is_active = TRUE
                """, Integer.class, actor.id(), classTermId, semesterSubjectId) == 0) {
            throw forbidden();
        }
    }

    public void requireClass(Actor actor, int classTermId) {
        if (TEACHER.equals(actor.role()) && db.queryForObject("""
                SELECT COUNT(*) FROM teaching_assignment WHERE teacher_user_id = ?
                AND class_term_id = ? AND is_active = TRUE
                """, Integer.class, actor.id(), classTermId) == 0) {
            throw forbidden();
        }
    }

    public static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này.");
    }
}
