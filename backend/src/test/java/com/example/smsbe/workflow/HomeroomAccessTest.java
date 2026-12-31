package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class HomeroomAccessTest {
    private final Access access = mock(Access.class);
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final HomeroomController controller = new HomeroomController(db, access, null) {
        @Override Room room(int id, boolean lock) {
            return new Room(id, 2, 1, LocalDate.now().minusDays(1), LocalDate.now().plusDays(1), 7, "OPEN");
        }
    };
    private final HomeroomController.Entries empty = new HomeroomController.Entries(List.of());

    private void as(String role, int id, String... permissions) {
        when(access.require("HOMEROOM_VIEW")).thenReturn(
                new Access.Actor(id, "demo", "Demo", role, null, Set.of(permissions)));
    }

    private void forbidden(Runnable action) {
        var error = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test void rosterManagementDoesNotGrantAssessmentRights() {
        as(Access.ACADEMIC_STAFF, 8, "HOMEROOM_VIEW", "ROSTER_WRITE", "TEACHING_WRITE");
        forbidden(() -> controller.saveAttendance(1, LocalDate.now(), empty));
        forbidden(() -> controller.saveConduct(1, empty));
        forbidden(() -> controller.saveOutcomes(1, 3, empty));
        verifyNoInteractions(db);
    }

    @Test void subjectTeacherCannotRecordConductForAnotherHomeroom() {
        as(Access.TEACHER, 8, "HOMEROOM_VIEW", "GRADE_WRITE");
        forbidden(() -> controller.saveConduct(1, empty));
        forbidden(() -> controller.saveAttendance(1, LocalDate.now(), empty));
        verifyNoInteractions(db);
    }

    @Test void homeroomTeacherCanSeeOtherSubjectsButCannotWriteThem() {
        as(Access.TEACHER, 7, "HOMEROOM_VIEW", "GRADE_WRITE");
        doThrow(Access.forbidden()).when(access).requireTeaching(any(),eq(1),eq(3));
        when(db.queryForList(anyString(),eq(String.class),eq(3),eq(2))).thenReturn(List.of("Giáo dục thể chất"));
        controller.outcomes(1,3);
        forbidden(() -> controller.saveOutcomes(1,3,empty));
    }

    @Test void assignedTeacherCanReadConduct() {
        as(Access.TEACHER, 7, "HOMEROOM_VIEW");
        controller.conduct(1);
    }

    @Test void classGradeBoardRequiresHomeroomAssignment() {
        as(Access.TEACHER, 8, "HOMEROOM_VIEW", "GRADE_VIEW");
        forbidden(() -> controller.grades(1));
        as(Access.ACADEMIC_STAFF, 7, "HOMEROOM_VIEW", "GRADE_VIEW");
        forbidden(() -> controller.grades(1));
        verifyNoInteractions(db);
    }
}
