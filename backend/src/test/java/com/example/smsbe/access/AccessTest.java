package com.example.smsbe.access;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccessTest {
    @Test
    void adminKeepsOnlySystemPermissionsEvenIfLegacyAcademicGrantsArePresent() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        when(db.queryForList(anyString(), eq(String.class), eq(1)))
                .thenReturn(List.of("USER_MANAGE", "ROLE_MANAGE", "CONFIG_VIEW", "CONFIG_WRITE",
                        "STUDENT_WRITE", "GRADE_WRITE", "REPORT_VIEW", "REPORT_PUBLISH", "SELF_VIEW"));
        var credentials = new Access.Credentials(
                new Access.Actor(1, "admin", "Quản trị", Access.ADMIN, null, Set.of()), 1, "unused", false);

        assertEquals(Set.of("USER_MANAGE", "ROLE_MANAGE"),
                new Access(db).permissions(credentials).permissions());
        assertFalse(Access.canGrant(Access.ADMIN, "CONFIG_VIEW"));
        assertFalse(Access.canGrant(Access.ADMIN, "CONFIG_WRITE"));
        assertFalse(Access.canGrant(Access.ADMIN, "SCHOOL_WRITE"));
        assertFalse(Access.canGrant(Access.ADMIN, "GRADE_APPROVE"));
    }

    @Test
    void academicStaffCanViewAndChangeAcademicConfiguration() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        when(db.queryForList(anyString(), eq(String.class), eq(2)))
                .thenReturn(List.of("CONFIG_VIEW", "CONFIG_WRITE", "SCHOOL_WRITE", "USER_MANAGE"));
        var credentials = new Access.Credentials(
                new Access.Actor(2, "giaovu", "Giáo vụ", Access.ACADEMIC_STAFF, null, Set.of()), 2, "unused", false);

        assertEquals(Set.of("CONFIG_VIEW", "CONFIG_WRITE", "SCHOOL_WRITE"),
                new Access(db).permissions(credentials).permissions());
        assertTrue(Access.canGrant(Access.ACADEMIC_STAFF, "CONFIG_VIEW"));
        assertTrue(Access.canGrant(Access.ACADEMIC_STAFF, "CONFIG_WRITE"));
        assertFalse(Access.canGrant(Access.ACADEMIC_STAFF, "USER_MANAGE"));
    }

    @Test
    void reportRoleGetsSchoolWideReportingWithoutReservedGrants() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        when(db.queryForList(anyString(), eq(String.class), eq(5)))
                .thenReturn(List.of("REPORT_VIEW", "USER_MANAGE", "ROLE_MANAGE", "SELF_VIEW"));
        var credentials = new Access.Credentials(
                new Access.Actor(8, "hieutruong", "Ban giám hiệu", "BAN_GIAM_HIEU", null, Set.of()), 5, "unused", false);

        Access.Actor actor = new Access(db).permissions(credentials);

        assertEquals(Set.of("REPORT_VIEW"), actor.permissions());
        assertTrue(Access.isSchoolWide(actor));
        assertFalse(Access.canGrant(Access.TEACHER, "REPORT_VIEW"));
        assertTrue(Access.canGrant(Access.TEACHER, "GRADE_WRITE"));
        assertFalse(Access.canGrant(Access.STUDENT, "STUDENT_VIEW"));
        assertTrue(Access.canGrant(Access.STUDENT, "SELF_VIEW"));
    }
}
