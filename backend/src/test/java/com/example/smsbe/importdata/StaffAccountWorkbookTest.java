package com.example.smsbe.importdata;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static com.example.smsbe.importdata.StaffAccountWorkbook.*;
import static org.junit.jupiter.api.Assertions.*;

class StaffAccountWorkbookTest {
    @Test
    void preservesExcelRowNumbersAndDistinctLoginsForIdenticalNames() throws IOException {
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(template()))) {
            var sheet = book.getSheet("Tài khoản");
            for (int index : List.of(1, 3)) {
                var row = sheet.createRow(index);
                row.createCell(0).setCellValue("Lê Minh Anh");
                row.createCell(1).setCellValue("anh" + index + "@qlhs.com");
            }
            assertEquals(List.of(new Entry(2, "Lê Minh Anh", "anh1@qlhs.com"),
                    new Entry(4, "Lê Minh Anh", "anh3@qlhs.com")), read(file(book)));
        }
    }

    @Test
    void rejectsFormulasAndAdditionalRoleColumn() throws IOException {
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(template()))) {
            var row = book.getSheet("Tài khoản").createRow(1);
            row.createCell(0).setCellValue("Lê Minh Anh");
            row.createCell(1).setCellFormula("A2");
            assertThrows(ResponseStatusException.class, () -> read(file(book)));
            row.removeCell(row.getCell(1));
            row.createCell(1).setCellValue("anh@qlhs.com");
            row.createCell(2).setCellValue("ADMIN");
            assertThrows(ResponseStatusException.class, () -> read(file(book)));
        }
    }

    @Test
    void exportsRoleAndTemporaryPasswordAsText() throws IOException {
        var entry = new Credential("=1+1", "anh@qlhs.com", "temporary");
        assertFalse(entry.toString().contains(entry.password()));
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(handoff("Giáo viên", List.of(entry))))) {
            var sheet = book.getSheet("Tài khoản");
            assertEquals(2, sheet.getPhysicalNumberOfRows());
            var row = sheet.getRow(1);
            assertEquals(CellType.STRING, row.getCell(0).getCellType());
            assertEquals("Giáo viên", row.getCell(1).getStringCellValue());
            assertEquals(entry.username(), row.getCell(2).getStringCellValue());
            assertEquals(entry.password(), row.getCell(3).getStringCellValue());
        }
    }

    private static MockMultipartFile file(XSSFWorkbook book) throws IOException {
        var bytes = new ByteArrayOutputStream();
        book.write(bytes);
        return new MockMultipartFile("file", "staff.xlsx", null, bytes.toByteArray());
    }
}
