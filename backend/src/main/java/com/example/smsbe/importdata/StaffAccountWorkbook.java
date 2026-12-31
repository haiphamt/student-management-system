package com.example.smsbe.importdata;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.example.smsbe.importdata.AccountWorkbook.*;

public final class StaffAccountWorkbook {
    private static final List<String> HEADERS = List.of("Họ và tên", "Tên đăng nhập");
    public static final int MAX_ROWS = 500;

    private StaffAccountWorkbook() {}

    public record Entry(int row, String name, String username) {}
    public record Credential(String name, String username, String password) {
        @Override public String toString() { return "[redacted]"; }
    }

    public static byte[] template() {
        return writeWorkbook(book -> {
            writeHeader(book, book.createSheet("Tài khoản"), HEADERS, 36, 42);
            var guide = book.createSheet("Hướng dẫn");
            writeHeader(book, guide, List.of("Cấp tài khoản theo vai trò"), 98);
            writeRow(guide.createRow(1), List.of("Mỗi tệp gồm một vai trò. Chọn vai trò tương ứng trên web."));
            writeRow(guide.createRow(2), List.of("Điền từ dòng 2 ở trang Tài khoản. Ví dụ Nguyễn Văn An, annguyenv@qlhs.com."));
            writeRow(guide.createRow(3), List.of("Mỗi người dùng một tên đăng nhập riêng, kể cả khi trùng họ tên."));
        });
    }

    public static List<Entry> read(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > 2 * 1024 * 1024 || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw invalid("Chọn tệp .xlsx có dữ liệu và dung lượng tối đa 2 MB.");
        }
        try (var input = file.getInputStream(); var book = new XSSFWorkbook(input)) {
            var sheet = book.getSheet("Tài khoản");
            if (sheet == null || sheet.getRow(0) == null || !values(sheet.getRow(0)).equals(HEADERS)) {
                throw invalid("Dùng mẫu Tài khoản gồm hai cột Họ và tên và Tên đăng nhập.");
            }
            var entries = new ArrayList<Entry>();
            for (var row : sheet) {
                if (row.getRowNum() == 0) continue;
                var fields = values(row);
                if (fields.stream().allMatch(String::isBlank)) continue;
                if (entries.size() >= MAX_ROWS) throw invalid("Chỉ cấp tối đa " + MAX_ROWS + " tài khoản mỗi lần.");
                entries.add(new Entry(row.getRowNum() + 1, fields.get(0), fields.get(1)));
            }
            return entries;
        } catch (IOException | EncryptedDocumentException | IllegalArgumentException | POIXMLException ex) {
            throw invalid("Không đọc được tệp. Kiểm tra định dạng Excel và mật khẩu bảo vệ.");
        }
    }

    private static List<String> values(Row row) {
        String[] fields = {"", ""};
        for (var cell : row) {
            if (cell.getCellType() == CellType.BLANK) continue;
            if (cell.getCellType() != CellType.STRING || cell.getColumnIndex() >= fields.length) {
                throw invalid("Dòng " + (row.getRowNum() + 1) + " chỉ nhận văn bản ở cột A và B.");
            }
            fields[cell.getColumnIndex()] = cell.getStringCellValue().strip();
        }
        return List.of(fields);
    }

    public static byte[] handoff(String role, List<Credential> credentials) {
        return writeWorkbook(book -> {
            var sheet = book.createSheet("Tài khoản");
            writeHeader(book, sheet, List.of("Họ và tên", "Vai trò", "Tên đăng nhập", "Mật khẩu tạm thời"), 36, 30, 42, 34);
            int index = 1;
            for (var item : credentials) {
                writeRow(sheet.createRow(index++), List.of(item.name(), role, item.username(), item.password()));
            }
        });
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
