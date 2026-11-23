package com.example.smsbe.importdata;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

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
            assertTrue(result.issues().stream().anyMatch(issue -> WorkbookInput.TERMS.equals(issue.sheet()) && Integer.valueOf(9).equals(issue.row())));
            assertTrue(result.issues().stream().anyMatch(issue -> WorkbookInput.ACCOUNTS.equals(issue.sheet()) && issue.row() == null));
        }
    }
}
