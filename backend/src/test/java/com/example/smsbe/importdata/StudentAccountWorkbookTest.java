package com.example.smsbe.importdata;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import static com.example.smsbe.importdata.StudentAccountWorkbook.*;
import static org.junit.jupiter.api.Assertions.*;

class StudentAccountWorkbookTest {
    @Test
    void matchesValidRowsAndReportsDuplicatesConflictsAndInvalidDates() throws IOException {
        var dob = LocalDate.of(2011, 1, 2);
        var roster = List.of(
                new RosterStudent(7, "HS000008", "Nguyễn Hải An", dob, "10A1"),
                new RosterStudent(8, "HS008", "Lê Minh Anh", dob, "10A2"),
                new RosterStudent(9, null, "Trần Tiến", dob, "10A2"));
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(template()))) {
            var sheet = workbook.getSheet("Học sinh");
            assertEquals(1, sheet.getPhysicalNumberOfRows());
            write(sheet, 1, "", "NGUYỄN HẢI AN", "02/01/2011", "10a1");
            write(sheet, 2, "HS-000007");
            write(sheet, 3, "HS008", "Lê Minh Anh", "2011-01-02", "10A1");
            write(sheet, 4, "HS008", "Lê Minh Anh", "31/02/2011");
            write(sheet, 5, "HS000008");
            write(sheet, 6, "9");
            write(sheet, 7, "", "Trần Tiến");
            write(sheet, 8, "HS404");
            var result = match(file(workbook), roster);
            assertEquals(List.of(new Match(2, 7), new Match(6, 8), new Match(7, 9)), result.matches());
            assertEquals(List.of(3, 4, 5, 8, 9), result.issues().stream().map(RowIssue::row).toList());
        }
    }

    @Test
    void selectsTheChosenTermFromASchoolWorkbookAndChecksItsClass() throws IOException {
        var dob = LocalDate.of(2011, 1, 2);
        var roster = List.of(
                new RosterStudent(42, "HS000043", "Hà Minh Châu", dob, "10A1"),
                new RosterStudent(43, "LOCAL-43", "Mai Lan Anh", dob, "10A2"));
        try (var workbook = new XSSFWorkbook()) {
            var students = workbook.createSheet("Học sinh");
            write(students, 0, "Mã học sinh nguồn", "Họ và tên", "Ngày sinh");
            write(students, 1, "HS000043", "Hà Minh Châu");
            var date = students.getRow(1).createCell(2);
            var format = workbook.createCellStyle();
            format.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            date.setCellStyle(format);
            date.setCellValue(dob);
            write(students, 2, "LOCAL-43", "Mai Lan Anh", "02/01/2011");
            write(students, 3, "OLD-44", "Đặng Minh Quân", "02/01/2011");

            var placements = workbook.createSheet("Xếp lớp");
            write(placements, 0, "Năm học", "Học kỳ", "Tên lớp", "Mã học sinh nguồn");
            write(placements, 1, "2026-2027", "1", "10A1", "HS000043");
            write(placements, 2, "2026-2027", "1", "10A3", "LOCAL-43");
            write(placements, 3, "2026-2027", "2", "10A2", "LOCAL-43");
            write(placements, 4, "2026-2027", "1", "10A2", "MISSING");
            write(placements, 5, "2025-2026", "1", "10A3", "OLD-44");

            var result = match(file(workbook), roster, "2026-2027", 1);
            assertEquals(List.of(new Match(2, 42)), result.matches());
            assertEquals(List.of(3, 5), result.issues().stream().map(RowIssue::row).toList());
            assertTrue(result.issues().get(0).message().contains("Lớp"));
            assertTrue(result.issues().get(1).message().contains("Trang Xếp lớp"));
        }
    }

    @Test
    void handoffKeepsFormulaLikeDataAsTextAndCollidingClassNamesOnSeparateSheets() throws IOException {
        var first = new Credential("=1+1", "Hà Minh Châu", "10/A1", "chauham@qlhs.com", "+temporary1");
        var second = new Credential("HS43", "Mai Lan Anh", "10?A1", "anhmail@qlhs.com", "=temporary2");
        assertFalse(first.toString().contains(first.password()));
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(handoff(List.of(first, second))))) {
            assertEquals(2, workbook.getNumberOfSheets());
            assertNotEquals(workbook.getSheetName(0), workbook.getSheetName(1));
            assertEquals(CellType.STRING, workbook.getSheetAt(0).getRow(1).getCell(0).getCellType());
            assertEquals(first.code(), workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
            assertEquals(CellType.STRING, workbook.getSheetAt(1).getRow(1).getCell(4).getCellType());
            assertEquals(second.password(), workbook.getSheetAt(1).getRow(1).getCell(4).getStringCellValue());
        }
    }

    private void write(Sheet sheet, int rowIndex, String... cells) {
        var row = sheet.createRow(rowIndex);
        for (int index = 0; index < cells.length; index++) {
            row.createCell(index).setCellValue(cells[index]);
        }
    }

    private MockMultipartFile file(XSSFWorkbook workbook) throws IOException {
        var bytes = new ByteArrayOutputStream();
        workbook.write(bytes);
        return new MockMultipartFile("file", "students.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray());
    }
}
