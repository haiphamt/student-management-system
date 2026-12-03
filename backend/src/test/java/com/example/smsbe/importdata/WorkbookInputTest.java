package com.example.smsbe.importdata;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

class WorkbookInputTest {
    @Test
    void readsExcelDatesAndReportsExactFormulaRow() throws Exception {
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet(WorkbookInput.TERMS);
            var header = sheet.createRow(0);
            String[] labels = {"Năm học", "Học kỳ", "Ngày bắt đầu", "Ngày kết thúc", "Trạng thái học kỳ", "Năm hiện hành"};
            for (int i = 0; i < labels.length; i++) header.createCell(i).setCellValue(labels[i]);

            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("2026-2027");
            row.createCell(1).setCellValue(1);
            var startDate = row.createCell(2);
            var style = workbook.createCellStyle();
            style.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            startDate.setCellStyle(style);
            startDate.setCellValue(LocalDate.of(2026, 9, 1));
            row.createCell(3).setCellValue("10/01/2027");
            row.createCell(4).setCellValue("Đang mở");
            row.createCell(5).setCellValue("Có");

            var formulaRow = sheet.createRow(8);
            formulaRow.createCell(1).setCellFormula("1+1");
            workbook.write(bytes);

            var file = new MockMultipartFile("file", "workbook.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray());
            var result = WorkbookInput.read(file);
            assertEquals(1, result.rows().get(WorkbookInput.TERMS).size());
            var data = result.rows().get(WorkbookInput.TERMS).get(0);
            assertEquals(2, data.row());
            assertEquals(1, data.integer(1));
            assertEquals(LocalDate.of(2026, 9, 1), data.date(2));
            assertEquals(LocalDate.of(2027, 1, 10), data.date(3));
            assertTrue(result.issues().stream().anyMatch(issue -> WorkbookInput.TERMS.equals(issue.sheet()) && Integer.valueOf(9).equals(issue.row()) && "B9".equals(issue.cell())));
            assertTrue(result.issues().stream().anyMatch(issue -> WorkbookInput.ACCOUNTS.equals(issue.sheet()) && issue.row() == null));
        }
    }

    @Test
    void rejectsPrivilegedWorksheetsWithoutPlanningWrites() throws Exception {
        var workbook = WorkbookInput.readAdmissions(admissionsFile(true, false));
        assertEquals(1, workbook.rows().get(WorkbookInput.STUDENTS).size());
        assertEquals(WorkbookInput.ACCOUNTS, workbook.issues().get(0).sheet());
        var db = mock(JdbcTemplate.class);
        var result = new SchoolImport(db).planAdmissions(workbook, true);
        assertFalse(result.canImport());
        assertFalse(result.committed());
        assertEquals(Map.of(WorkbookInput.STUDENTS, 0), result.counts());
        verifyNoInteractions(db);
    }

    @Test
    void admissionPreviewChecksSemesterStatusAndIdentifiesTheAdmissionDateCell() throws Exception {
        var workbook = WorkbookInput.readAdmissions(admissionsFile(false, false));
        assertTrue(workbook.issues().isEmpty());
        var db = mock(JdbcTemplate.class);
        var term = mock(ResultSet.class);
        LocalDate today = LocalDate.now();
        when(term.getInt(1)).thenReturn(1);
        when(term.getString(2)).thenReturn("2026-2027");
        when(term.getObject(4, LocalDate.class)).thenReturn(today.minusMonths(1));
        when(term.getObject(5, LocalDate.class)).thenReturn(today.plusMonths(1));
        when(term.getString(6)).thenReturn("CLOSED", "CLOSED", "OPEN");
        when(term.getInt(7)).thenReturn(15);
        when(term.getInt(8)).thenReturn(20);
        doAnswer(call -> {
            call.getArgument(1, RowCallbackHandler.class).processRow(term);
            return null;
        }).when(db).query(contains("FROM semester s"), any(RowCallbackHandler.class));

        var importer = new SchoolImport(db);
        var closed = importer.planAdmissions(workbook, false);
        assertFalse(closed.canImport());
        assertEquals("D2", closed.issues().get(0).cell());

        var legacy = importer.planAdmissions(WorkbookInput.readAdmissions(admissionsFile(false, true)), false);
        assertFalse(legacy.canImport());
        assertEquals("E2", legacy.issues().get(0).cell());

        var open = importer.planAdmissions(workbook, false);
        assertTrue(open.canImport());
        assertFalse(open.committed());
        assertEquals(Map.of(WorkbookInput.STUDENTS, 1), open.counts());
    }

    private MockMultipartFile admissionsFile(boolean includeAccountSheet, boolean legacySourceColumn) throws Exception {
        byte[] template = WorkbookInput.admissionTemplate();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(template));
             var bytes = new ByteArrayOutputStream()) {
            var sheet = workbook.getSheet(WorkbookInput.STUDENTS);
            var header = sheet.getRow(0);
            if (legacySourceColumn) {
                for (int i = header.getLastCellNum() - 1; i >= 0; i--) {
                    String label = header.getCell(i).getStringCellValue();
                    if (header.getCell(i + 1) == null) header.createCell(i + 1);
                    header.getCell(i + 1).setCellValue(label);
                }
                header.getCell(0).setCellValue("Mã học sinh nguồn");
            } else {
                assertEquals("Họ và tên", header.getCell(0).getStringCellValue());
                assertEquals(7, header.getLastCellNum());
            }
            var row = sheet.createRow(1);
            LocalDate today = LocalDate.now();
            String[] values = {"Nguyễn Minh An", "Nam", today.minusYears(16).toString(),
                    today.toString(), "an@example.test", "Thành phố Hồ Chí Minh"};
            int first = legacySourceColumn ? 1 : 0;
            if (legacySourceColumn) row.createCell(0).setCellValue("HS260001");
            for (int i = 0; i < values.length; i++) row.createCell(i + first).setCellValue(values[i]);
            if (includeAccountSheet) workbook.createSheet(WorkbookInput.ACCOUNTS).createRow(0).createCell(0).setCellValue("Tài khoản");
            workbook.write(bytes);
            return new MockMultipartFile("file", "admissions.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray());
        }
    }
}
