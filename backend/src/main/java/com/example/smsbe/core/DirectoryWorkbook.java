package com.example.smsbe.core;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

final class DirectoryWorkbook {
    private DirectoryWorkbook() {}

    static byte[] rosterTemplate() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            header(workbook.createSheet("Xếp lớp"), List.of("MSHS", "Lớp"), 18, 24);
            return bytes(workbook);
        }
    }

    static byte[] students(List<StudentsController.Student> students) throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Học sinh");
            var labels = List.of("MSHS", "Họ và tên", "Ngày sinh", "Giới tính", "Email", "Trạng thái");
            header(sheet, labels, 16, 32, 16, 14, 38, 22);
            var date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            int index = 1;
            for (var student : students) {
                Row row = sheet.createRow(index++);
                row.createCell(0).setCellValue(student.studentCode());
                row.createCell(1).setCellValue(student.name());
                var birthday = row.createCell(2);
                birthday.setCellValue(student.dob());
                birthday.setCellStyle(date);
                row.createCell(3).setCellValue("F".equals(student.gender()) ? "Nữ" : "Nam");
                row.createCell(4).setCellValue(student.email());
                row.createCell(5).setCellValue("ACTIVE".equals(student.status()) ? "Đang hoạt động" : "Đã nghỉ");
            }
            sheet.setAutoFilter(new CellRangeAddress(0, index - 1, 0, labels.size() - 1));
            return bytes(workbook);
        }
    }

    private static void header(Sheet sheet, List<String> labels, int... widths) {
        var font = sheet.getWorkbook().createFont();
        font.setBold(true);
        var style = sheet.getWorkbook().createCellStyle();
        style.setFont(font);
        var row = sheet.createRow(0);
        for (int i = 0; i < labels.size(); i++) {
            var cell = row.createCell(i);
            cell.setCellValue(labels.get(i));
            cell.setCellStyle(style);
            sheet.setColumnWidth(i, widths[i] * 256);
        }
        sheet.createFreezePane(0, 1);
    }

    private static byte[] bytes(XSSFWorkbook workbook) throws IOException {
        var output = new ByteArrayOutputStream();
        workbook.write(output);
        return output.toByteArray();
    }

    static ResponseEntity<byte[]> download(String filename, byte[] content) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(content);
    }
}
