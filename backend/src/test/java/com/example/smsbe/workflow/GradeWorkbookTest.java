package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.smsbe.workflow.AcademicWorkflow.record;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

class GradeWorkbookTest {
    private final AcademicWorkflow grades = mock(AcademicWorkflow.class);
    private final Access access = mock(Access.class);
    private final GradeWorkbook excel = new GradeWorkbook(grades, access);

    @BeforeEach
    void setUp() {
        when(access.require("GRADE_WRITE")).thenReturn(new Access.Actor(4,"gv","GV",Access.TEACHER,null,Set.of("GRADE_WRITE", "GRADE_VIEW")));
        when(grades.scope(2, 3)).thenReturn(1);
        when(grades.gradebook(2, 3)).thenReturn(book("8.50", 1));
    }

    @Test
    void exportCanReenterAnOpenColumnWithZeroAndLeavesBlankAndLockedScoresUnchanged() throws Exception {
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(excel.export(2, 3)))) {
            Sheet sheet = workbook.getSheet("Bảng điểm");
            assertEquals("TX 1", sheet.getRow(0).getCell(2).getStringCellValue());
            assertEquals("Giữa kỳ 1", sheet.getRow(0).getCell(3).getStringCellValue());
            assertEquals("Điểm TB", sheet.getRow(0).getCell(4).getStringCellValue());
            assertEquals(CellType.STRING, sheet.getRow(1).getCell(0).getCellType());
            assertEquals(CellType.NUMERIC, sheet.getRow(1).getCell(2).getCellType());
            assertEquals(8.5, sheet.getRow(1).getCell(2).getNumericCellValue());
            assertTrue(workbook.isSheetHidden(workbook.getSheetIndex("Phạm vi")));
            sheet.getRow(1).getCell(2).setCellValue(0);
            sheet.getRow(2).getCell(2).setBlank();

            var file = file(workbook);
            var preview = excel.importFile(2, 3, file, null);
            assertTrue(preview.canImport());
            assertEquals(1, preview.changes().size());
            assertEquals(new BigDecimal("8.50"), preview.changes().get(0).oldScore());
            assertEquals(BigDecimal.ZERO, preview.changes().get(0).newScore());
            verify(grades, never()).draft(anyInt(), any());

            var committed = excel.importFile(2, 3, file, preview.previewKey());
            assertEquals(1, committed.updatedCount());
            verify(grades).semester(1, true);
            verify(grades).draft(7, new AcademicWorkflow.ScoreEdits(List.of(new AcademicWorkflow.ScoreEdit(10, BigDecimal.ZERO))));
        }
    }

    @Test
    void reportsInvalidCellsFromMultipleColumnsWithoutSavingValidCells() throws Exception {
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(excel.export(2, 3)))) {
            Sheet sheet = workbook.getSheet("Bảng điểm");
            sheet.getRow(1).getCell(2).setCellValue("9,25");
            sheet.getRow(1).getCell(3).setCellValue(9);
            sheet.getRow(2).getCell(2).setCellValue(11);
            var result = excel.importFile(2, 3, file(workbook), null);
            assertFalse(result.canImport());
            assertEquals(1, result.changes().size());
            assertEquals(List.of("D", "C"), result.issues().stream().map(GradeWorkbook.Issue::column).toList());
            verify(grades, never()).draft(anyInt(), any());
        }
    }

    @Test
    void rejectsCommittingAfterExistingScoreChangesSincePreview() throws Exception {
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(excel.export(2, 3)))) {
            workbook.getSheetAt(0).getRow(1).getCell(2).setCellValue(9);
            var file = file(workbook);
            var preview = excel.importFile(2, 3, file, null);
            when(grades.gradebook(2, 3)).thenReturn(book("7.00", 2));
            var failure = assertThrows(ResponseStatusException.class, () -> excel.importFile(2, 3, file, preview.previewKey()));
            assertEquals(409, failure.getStatusCode().value());
            verify(grades, never()).draft(anyInt(), any());
        }
    }

    @Test
    void rejectsDuplicateStudentCodesAndWorkbookFromAnotherClass() throws Exception {
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(excel.export(2, 3)))) {
            workbook.getSheetAt(0).getRow(2).getCell(0).setCellValue("HS-000010");
            assertFalse(excel.importFile(2, 3, file(workbook), null).canImport());

            workbook.getSheet("Phạm vi").getRow(0).getCell(0).setCellValue("999");
            var result = excel.importFile(2, 3, file(workbook), null);
            assertFalse(result.canImport());
            assertEquals(0, result.issues().get(0).row());
            verify(grades, never()).draft(anyInt(), any());
        }
    }

    private static Map<String, Object> book(String score, int revision) {
        return record("students", List.of(
                record("id", 10, "studentCode", "HS000010", "name", "Học sinh A", "subjectAverage", new BigDecimal("8.50")),
                record("id", 11, "studentCode", "HS000011", "name", "Học sinh B", "subjectAverage", null)),
                "entryOpen", true,
                "columns", List.of(
                        record("id", 7, "typeName", "Thường xuyên", "columnNo", 1, "lockedAt", null,
                                "eligibleStudentIds", List.of(10, 11),
                                "entries", List.of(record("studentId", 10, "score", new BigDecimal(score), "revision", revision),
                                        record("studentId", 11, "score", BigDecimal.TEN, "revision", 1))),
                        record("id", 8, "typeName", "Giữa kỳ", "columnNo", 1, "lockedAt", "2026-11-30T14:00:00",
                                "eligibleStudentIds", List.of(10, 11),
                                "entries", List.of(record("studentId", 10, "score", BigDecimal.ONE, "revision", 1)))));
    }

    private static MockMultipartFile file(XSSFWorkbook workbook) throws Exception {
        try (var out = new ByteArrayOutputStream()) {
            workbook.write(out);
            return new MockMultipartFile("file", "Bang_diem.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }
}
