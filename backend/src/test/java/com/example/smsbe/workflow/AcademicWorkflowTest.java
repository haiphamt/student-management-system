package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AcademicWorkflowTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        Access access = mock(Access.class);
        when(access.require("GRADE_WRITE")).thenReturn(new Access.Actor(1, "teacher", "Teacher", Access.TEACHER, null,
                Set.of("GRADE_WRITE")));

        LocalDate assessedOn = LocalDate.of(2026, 12, 1);
        var column = new AcademicWorkflow.Column(7, 2, 3, 4, assessedOn, null);
        var semester = new AcademicWorkflow.Semester(4, assessedOn.minusMonths(2), assessedOn.plusMonths(2),
                "OPEN", 1, BigDecimal.valueOf(5), BigDecimal.valueOf(5), "WEIGHTED", null);
        when(db.query(contains("SELECT ss.id,ss.class_term_id"), ArgumentMatchers.<RowMapper<AcademicWorkflow.Column>>any(), eq(7)))
                .thenReturn(List.of(column));
        when(db.query(contains("FROM semester WHERE id=?"), ArgumentMatchers.<RowMapper<AcademicWorkflow.Semester>>any(), eq(4)))
                .thenReturn(List.of(semester));
        when(db.queryForList(contains("SELECT DISTINCT student_id FROM class_detail"), eq(Integer.class), eq(2),
                eq(assessedOn.plusDays(1).atStartOfDay()), eq(assessedOn.atStartOfDay())))
                .thenReturn(List.of(1, 2, 3, 5));

        mvc = MockMvcBuilders.standaloneSetup(new WorkflowController(new AcademicWorkflow(db, access), mock(AcademicReports.class))).build();
    }

    @Test
    void reportsEveryInvalidStudentAndDoesNotSaveValidRowsFromSameColumn() throws Exception {
        mvc.perform(put("/v1/workflow/columns/7/entries").contentType(MediaType.APPLICATION_JSON).content("""
                {"entries": [
                  {"studentId": 1, "score": 8},
                  {"studentId": 2, "score": 11},
                  {"studentId": 3, "score": 8.125},
                  {"studentId": 4, "score": null},
                  {"studentId": 5, "score": 6},
                  {"studentId": 5, "score": 9}
                ]}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.issues.length()").value(4))
                .andExpect(jsonPath("$.issues[0].studentId").value(2))
                .andExpect(jsonPath("$.issues[0].message").value(containsString("0 đến 10")))
                .andExpect(jsonPath("$.issues[1].studentId").value(3))
                .andExpect(jsonPath("$.issues[1].message").value(containsString("2 chữ số thập phân")))
                .andExpect(jsonPath("$.issues[2].studentId").value(4))
                .andExpect(jsonPath("$.issues[2].message").value(containsString("thuộc lớp vào ngày kiểm tra")))
                .andExpect(jsonPath("$.issues[3].studentId").value(5))
                .andExpect(jsonPath("$.issues[3].message").value(containsString("xuất hiện nhiều lần")));

        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void requiresZeroForConfirmedAbsence() throws Exception {
        mvc.perform(put("/v1/workflow/columns/7/entries").contentType(MediaType.APPLICATION_JSON).content("""
                {"entries":[{"studentId":1,"score":4,"absentZero":true},{"studentId":2,"score":null,"absentZero":true}]}
                """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.issues.length()").value(2));
        verify(db, never()).update(anyString(), any(Object[].class));

        mvc.perform(put("/v1/workflow/columns/7/entries").contentType(MediaType.APPLICATION_JSON).content("""
                {"entries":[{"studentId":1,"score":0,"absentZero":true}]}
                """)).andExpect(status().isOk());
        verify(db).update(contains("INSERT INTO score_entry"), eq(7), eq(1), eq(BigDecimal.ZERO), eq(true));
    }

    @Test
    void savesZeroAndDeletesAnEmptyScore() throws Exception {
        mvc.perform(put("/v1/workflow/columns/7/entries").contentType(MediaType.APPLICATION_JSON).content("""
                {"entries": [{"studentId": 1, "score": 0}, {"studentId": 2, "score": null}]}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200));

        verify(db).update(contains("INSERT INTO score_entry"), eq(7), eq(1), eq(BigDecimal.ZERO), eq(false));
        verify(db).update(startsWith("DELETE FROM score_entry"), eq(7), eq(2));
    }
}
