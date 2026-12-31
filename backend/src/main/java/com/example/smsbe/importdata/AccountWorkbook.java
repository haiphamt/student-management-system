package com.example.smsbe.importdata;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

final class AccountWorkbook {
    private AccountWorkbook() {}

    static void writeHeader(XSSFWorkbook workbook, Sheet sheet, List<String> values, int... widths) {
        Row header = sheet.createRow(0);
        writeRow(header, values);
        var font = workbook.createFont();
        font.setBold(true);
        var style = workbook.createCellStyle();
        style.setFont(font);
        for (int index = 0; index < values.size(); index++) {
            header.getCell(index).setCellStyle(style);
            sheet.setColumnWidth(index, widths[index] * 256);
        }
        sheet.createFreezePane(0, 1);
    }

    static void writeRow(Row row, List<String> values) {
        for (int index = 0; index < values.size(); index++) {
            row.createCell(index, CellType.STRING).setCellValue(values.get(index));
        }
    }

    static byte[] writeWorkbook(Consumer<XSSFWorkbook> build) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            build.accept(workbook);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Không thể tạo tệp Excel.", failure);
        }
    }
}
