package com.example.smsbe.importdata;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class WorkbookInput {
    static final String TERMS = "Năm học và học kỳ";
    static final String CLASSES = "Lớp";
    static final String SUBJECTS = "Môn áp dụng";
    static final String STUDENTS = "Học sinh";
    static final String MEMBERSHIPS = "Xếp lớp";
    static final String TEACHERS = "Giáo viên";
    static final String ACCOUNTS = "Tài khoản";
    static final String ASSIGNMENTS = "Phân công giảng dạy";
    static final String WORKBOOK = "Tệp Excel";
    static final List<String> SHEETS = List.of(TERMS, CLASSES, SUBJECTS, STUDENTS, MEMBERSHIPS, TEACHERS, ACCOUNTS, ASSIGNMENTS);
    private static final List<List<String>> HEADERS = List.of(
            List.of("Năm học", "Học kỳ", "Ngày bắt đầu", "Ngày kết thúc", "Trạng thái học kỳ", "Năm hiện hành"),
            List.of("Năm học", "Học kỳ", "Khối", "Tên lớp"),
            List.of("Năm học", "Học kỳ", "Mã môn", "Tên môn", "Hệ số"),
            List.of("Mã học sinh nguồn", "Họ và tên", "Giới tính", "Ngày sinh", "Ngày tiếp nhận", "Email", "Địa chỉ", "Trạng thái"),
            List.of("Năm học", "Học kỳ", "Tên lớp", "Mã học sinh nguồn"),
            List.of("Mã giáo viên", "Họ và tên", "Tên đăng nhập", "Mã môn"),
            List.of("Tên đăng nhập", "Họ và tên", "Vai trò", "Mã học sinh nguồn"),
            List.of("Năm học", "Học kỳ", "Tên lớp", "Mã môn", "Mã giáo viên"));
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_ISSUES = 250;
    private static final DateTimeFormatter VI_DATE = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);

    record Issue(String sheet, Integer row, String message) {}
    record CellValue(String text, LocalDate excelDate) {}
    record Line(String sheet, int row, List<CellValue> values) {
        String text(int column) {
            return values.get(column).text();
        }

        String required(int column, int maxLength) {
            String text = text(column);
            if (text.isBlank() || text.length() > maxLength) {
                throw invalid(label(column) + " cần có từ 1 đến " + maxLength + " ký tự.");
            }
            return text;
        }

        int integer(int column) {
            try {
                return new BigDecimal(text(column)).intValueExact();
            } catch (NumberFormatException | ArithmeticException invalid) {
                throw invalid(label(column) + " cần là số nguyên.");
            }
        }

        BigDecimal weight(int column) {
            try {
                BigDecimal value = new BigDecimal(text(column).replace(',', '.')).stripTrailingZeros();
                if (value.signum() > 0 && value.compareTo(new BigDecimal("99999.999")) <= 0 && value.scale() <= 3) return value;
            } catch (NumberFormatException invalid) {
                // Report the same rule for text and out-of-range cells.
            }
            throw invalid(label(column) + " cần lớn hơn 0 và có tối đa ba chữ số thập phân.");
        }

        LocalDate date(int column) {
            CellValue cell = values.get(column);
            if (cell.excelDate() != null) return cell.excelDate();
            try {
                if (cell.text().contains("/")) return LocalDate.parse(cell.text(), VI_DATE);
                return LocalDate.parse(cell.text());
            } catch (DateTimeParseException invalid) {
                throw invalid(label(column) + " cần là ngày Excel hoặc ngày dạng dd/MM/yyyy, yyyy-MM-dd.");
            }
        }

        String label(int column) {
            return HEADERS.get(SHEETS.indexOf(sheet)).get(column);
        }
    }

    record Input(Map<String, List<Line>> rows, List<Issue> issues) {}
    static final class RowError extends RuntimeException {
        private static final long serialVersionUID = 1L;
        RowError(String message) { super(message); }
    }

    private WorkbookInput() {}

    static RowError invalid(String message) {
        return new RowError(message);
    }

    static void issue(List<Issue> issues, String sheet, Integer row, String message) {
        if (issues.size() < MAX_ISSUES) issues.add(new Issue(sheet, row, message));
        else if (issues.size() == MAX_ISSUES) {
            issues.add(new Issue(WORKBOOK, null, "Tệp còn lỗi khác. Sửa các lỗi trên rồi kiểm tra lại."));
        }
    }

    static Input read(MultipartFile file) {
        if (file.isEmpty() || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn tệp Excel .xlsx hợp lệ.");
        }

        Map<String, List<Line>> lines = new LinkedHashMap<>();
        List<Issue> issues = new ArrayList<>();
        var formatter = new DataFormatter(Locale.ROOT);
        try (var stream = file.getInputStream(); var workbook = new XSSFWorkbook(stream)) {
            int totalRows = 0;
            for (int sheetIndex = 0; sheetIndex < SHEETS.size(); sheetIndex++) {
                String name = SHEETS.get(sheetIndex);
                List<String> headers = HEADERS.get(sheetIndex);
                List<Line> data = new ArrayList<>();
                lines.put(name, data);
                var sheet = workbook.getSheet(name);
                if (sheet == null) {
                    issue(issues, name, null, "Thiếu trang tính “" + name + "”.");
                    continue;
                }
                Row header = sheet.getRow(0);
                if (!matchesHeader(header, headers, formatter, name)) {
                    issue(issues, name, 1, "Kiểm tra tiêu đề cột theo đúng thứ tự trong tệp mẫu.");
                    continue;
                }

                totalRows += sheet.getPhysicalNumberOfRows() - 1;
                if (totalRows > MAX_ROWS) {
                    return new Input(lines, List.of(new Issue(WORKBOOK, null, "Tệp nhập tối đa " + MAX_ROWS + " dòng dữ liệu.")));
                }
                for (Row row : sheet) {
                    if (row.getRowNum() == 0) continue;
                    int excelRow = row.getRowNum() + 1;
                    List<CellValue> values = new ArrayList<>();
                    try {
                        for (int col = 0; col < headers.size(); col++) {
                            var cell = row.getCell(col);
                            if (cell != null && (cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.ERROR)) {
                                throw invalid(headers.get(col) + " cần là giá trị đã lưu, thay công thức hoặc ô lỗi bằng giá trị.");
                            }
                            boolean date = cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell);
                            values.add(new CellValue(cell == null ? "" : formatter.formatCellValue(cell).strip(),
                                    date ? cell.getLocalDateTimeCellValue().toLocalDate() : null));
                        }
                        if (values.stream().allMatch(value -> value.text().isBlank())) continue;
                        data.add(new Line(name, excelRow, values));
                    } catch (RowError error) {
                        issue(issues, name, excelRow, error.getMessage());
                    }
                }
            }
        } catch (IOException | EncryptedDocumentException | IllegalArgumentException | org.apache.poi.ooxml.POIXMLException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không đọc được tệp Excel .xlsx. Kiểm tra định dạng và việc bảo vệ tệp.");
        }
        if (issues.isEmpty() && lines.values().stream().allMatch(List::isEmpty)) {
            issue(issues, WORKBOOK, null, "Tệp chưa có dữ liệu để nhập.");
        }
        return new Input(lines, issues);
    }

    private static boolean matchesHeader(Row row, List<String> headers, DataFormatter formatter, String name) {
        if (row == null) return false;
        for (int i = 0; i < headers.size(); i++) {
            String actual = textKey(formatter.formatCellValue(row.getCell(i)));
            if (ACCOUNTS.equals(name) && i == 3 && actual.equals("ma hoc sinh nguon (neu co)")) continue;
            if (!actual.equals(textKey(headers.get(i)))) return false;
        }
        return true;
    }

    static String textKey(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replace('đ', 'd').strip().replaceAll("\\s+", " ");
    }
}
