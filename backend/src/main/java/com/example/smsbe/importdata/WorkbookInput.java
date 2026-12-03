package com.example.smsbe.importdata;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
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
    private static final String INSTRUCTIONS = "Hướng dẫn";
    static final List<String> SHEETS = List.of(TERMS, CLASSES, SUBJECTS, STUDENTS, MEMBERSHIPS, TEACHERS, ACCOUNTS, ASSIGNMENTS);
    private static final List<String> STUDENT_HEADERS =
            List.of("Mã học sinh nguồn", "Họ và tên", "Giới tính", "Ngày sinh", "Ngày tiếp nhận", "Email", "Địa chỉ", "Trạng thái");
    private static final List<String> ADMISSION_HEADERS = STUDENT_HEADERS.subList(1, STUDENT_HEADERS.size());
    private static final List<List<String>> HEADERS = List.of(
            List.of("Năm học", "Học kỳ", "Ngày bắt đầu", "Ngày kết thúc", "Trạng thái học kỳ", "Năm hiện hành"),
            List.of("Năm học", "Học kỳ", "Khối", "Tên lớp"),
            List.of("Năm học", "Học kỳ", "Mã môn", "Tên môn", "Hệ số"),
            STUDENT_HEADERS,
            List.of("Năm học", "Học kỳ", "Tên lớp", "Mã học sinh nguồn"),
            List.of("Mã giáo viên", "Họ và tên", "Tên đăng nhập", "Mã môn"),
            List.of("Tên đăng nhập", "Họ và tên", "Vai trò", "Mã học sinh nguồn"),
            List.of("Năm học", "Học kỳ", "Tên lớp", "Mã môn", "Mã giáo viên"));
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_ISSUES = 250;
    private static final DateTimeFormatter VI_DATE = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);

    record Issue(String sheet, Integer row, String cell, String message) {}
    record CellValue(String text, LocalDate excelDate) {}
    record Line(String sheet, int row, List<CellValue> values, int leadingColumnsOmitted) {
        String text(int column) {
            return values.get(column - leadingColumnsOmitted).text();
        }

        String required(int column, int maxLength) {
            String text = text(column);
            if (text.isBlank()) throw invalid(column, label(column) + " là thông tin bắt buộc.");
            if (text.length() > maxLength) throw invalid(column, label(column) + " chỉ được tối đa " + maxLength + " ký tự.");
            return text;
        }

        int integer(int column) {
            try {
                return new BigDecimal(text(column)).intValueExact();
            } catch (NumberFormatException | ArithmeticException invalid) {
                throw invalid(column, label(column) + " cần là số nguyên.");
            }
        }

        BigDecimal weight(int column) {
            try {
                BigDecimal value = new BigDecimal(text(column).replace(',', '.')).stripTrailingZeros();
                if (value.signum() > 0 && value.compareTo(new BigDecimal("99999.999")) <= 0 && value.scale() <= 3) return value;
            } catch (NumberFormatException invalid) {
                // Report the same rule for text and out-of-range cells.
            }
            throw invalid(column, label(column) + " cần lớn hơn 0 và có tối đa ba chữ số thập phân.");
        }

        LocalDate date(int column) {
            CellValue cell = values.get(column - leadingColumnsOmitted);
            if (cell.excelDate() != null) return cell.excelDate();
            try {
                if (cell.text().contains("/")) return LocalDate.parse(cell.text(), VI_DATE);
                return LocalDate.parse(cell.text());
            } catch (DateTimeParseException invalid) {
                throw invalid(column, label(column) + " cần là ngày Excel hoặc ngày dạng dd/MM/yyyy, yyyy-MM-dd.");
            }
        }

        String label(int column) {
            return HEADERS.get(SHEETS.indexOf(sheet)).get(column);
        }

        Integer excelColumn(Integer column) {
            return column == null ? null : column - leadingColumnsOmitted;
        }
    }

    record Input(Map<String, List<Line>> rows, List<Issue> issues) {}
    static final class RowError extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final Integer column;
        RowError(Integer column, String message) { super(message); this.column = column; }
    }

    private WorkbookInput() {}

    static RowError invalid(String message) {
        return invalid(null, message);
    }

    static RowError invalid(Integer column, String message) {
        return new RowError(column, message);
    }

    static void issue(List<Issue> issues, String sheet, Integer row, String message) {
        issue(issues, sheet, row, null, message);
    }

    static void issue(List<Issue> issues, String sheet, Integer row, Integer column, String message) {
        String cell = row == null || column == null ? null : CellReference.convertNumToColString(column) + row;
        if (issues.size() < MAX_ISSUES) issues.add(new Issue(sheet, row, cell, message));
        else if (issues.size() == MAX_ISSUES) {
            issues.add(new Issue(WORKBOOK, null, null, "Tệp còn lỗi khác. Sửa các lỗi trên rồi kiểm tra lại."));
        }
    }

    static Input read(MultipartFile file) {
        return read(file, false);
    }

    static Input readAdmissions(MultipartFile file) {
        return read(file, true);
    }

    private static Input read(MultipartFile file, boolean admissionsOnly) {
        if (file.isEmpty() || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn tệp Excel .xlsx hợp lệ.");
        }

        Map<String, List<Line>> lines = new LinkedHashMap<>();
        List<Issue> issues = new ArrayList<>();
        var formatter = new DataFormatter(Locale.ROOT);
        try (var stream = file.getInputStream(); var workbook = new XSSFWorkbook(stream)) {
            if (admissionsOnly) {
                for (var sheet : workbook) {
                    String name = sheet.getSheetName();
                    if (!name.equalsIgnoreCase(STUDENTS) && !name.equalsIgnoreCase(INSTRUCTIONS)) {
                        issue(issues, name, null, "Tệp tiếp nhận chỉ dùng trang Học sinh và có thể kèm trang Hướng dẫn. Hãy dùng tệp mẫu tiếp nhận.");
                    }
                }
            }
            int totalRows = 0;
            for (String name : admissionsOnly ? List.of(STUDENTS) : SHEETS) {
                List<String> headers = HEADERS.get(SHEETS.indexOf(name));
                List<Line> data = new ArrayList<>();
                lines.put(name, data);
                var sheet = workbook.getSheet(name);
                if (sheet == null) {
                    issue(issues, name, null, "Thiếu trang tính “" + name + "”.");
                    continue;
                }
                Row header = sheet.getRow(0);
                if (header == null) {
                    issue(issues, name, 1, "Thiếu dòng tiêu đề của trang tính.");
                    continue;
                }
                int omitted = 0;
                if (admissionsOnly && !textKey(formatter.formatCellValue(header.getCell(0))).equals(textKey(STUDENT_HEADERS.get(0)))) {
                    headers = ADMISSION_HEADERS;
                    omitted = 1;
                }
                if (!checkHeader(issues, header, headers, formatter, name)) {
                    continue;
                }

                totalRows += sheet.getPhysicalNumberOfRows() - 1;
                if (totalRows > MAX_ROWS) {
                    return new Input(lines, List.of(new Issue(WORKBOOK, null, null, "Tệp nhập tối đa " + MAX_ROWS + " dòng dữ liệu.")));
                }
                for (Row row : sheet) {
                    if (row.getRowNum() == 0) continue;
                    int excelRow = row.getRowNum() + 1;
                    List<CellValue> values = new ArrayList<>();
                    try {
                        for (int col = 0; col < headers.size(); col++) {
                            var cell = row.getCell(col);
                            if (cell != null && (cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.ERROR)) {
                                throw invalid(col, headers.get(col) + " cần là giá trị đã lưu, thay công thức hoặc ô lỗi bằng giá trị.");
                            }
                            boolean date = cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell);
                            values.add(new CellValue(cell == null ? "" : formatter.formatCellValue(cell).strip(),
                                    date ? cell.getLocalDateTimeCellValue().toLocalDate() : null));
                        }
                        if (values.stream().allMatch(value -> value.text().isBlank())) continue;
                        data.add(new Line(name, excelRow, values, omitted));
                    } catch (RowError error) {
                        issue(issues, name, excelRow, error.column, error.getMessage());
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

    static byte[] admissionTemplate() throws IOException {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet(STUDENTS);
            var header = sheet.createRow(0);
            var bold = workbook.createFont();
            bold.setBold(true);
            var title = workbook.createCellStyle();
            title.setFont(bold);
            var dates = workbook.createCellStyle();
            dates.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            int[] widths = {30, 14, 17, 20, 36, 42, 21};
            for (int col = 0; col < ADMISSION_HEADERS.size(); col++) {
                var cell = header.createCell(col);
                cell.setCellValue(ADMISSION_HEADERS.get(col));
                cell.setCellStyle(title);
                sheet.setColumnWidth(col, widths[col] * 256);
            }
            sheet.setDefaultColumnStyle(2, dates);
            sheet.setDefaultColumnStyle(3, dates);
            sheet.createFreezePane(0, 1);

            var guide = workbook.createSheet(INSTRUCTIONS);
            guide.setColumnWidth(0, 93 * 256);
            var description = List.of("Nhập hồ sơ học sinh mới",
                    "Điền dữ liệu từ dòng 2 ở trang Học sinh. Giữ nguyên tên trang và dòng tiêu đề.",
                    "Hệ thống cấp mã học sinh khi xác nhận nhập thành công.",
                    "Email phải riêng cho từng học sinh. Giới tính nhập Nam hoặc Nữ.",
                    "Ngày sinh và ngày tiếp nhận nhập theo dd/MM/yyyy. Ngày tiếp nhận thuộc học kỳ đang mở.",
                    "Có thể để trống Trạng thái. Hệ thống mặc định là Đang hoạt động.");
            for (int row = 0; row < description.size(); row++) {
                var cell = guide.createRow(row).createCell(0);
                cell.setCellValue(description.get(row));
                if (row == 0) cell.setCellStyle(title);
            }
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private static boolean checkHeader(List<Issue> issues, Row row, List<String> headers, DataFormatter formatter, String name) {
        boolean valid = true;
        for (int i = 0; i < headers.size(); i++) {
            String actual = textKey(formatter.formatCellValue(row.getCell(i)));
            if (ACCOUNTS.equals(name) && i == 3 && actual.equals("ma hoc sinh nguon (neu co)")) continue;
            if (!actual.equals(textKey(headers.get(i)))) {
                issue(issues, name, 1, i, "Tiêu đề cột cần là “" + headers.get(i) + "” theo tệp mẫu.");
                valid = false;
            }
        }
        return valid;
    }

    static String textKey(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replace('đ', 'd').strip().replaceAll("\\s+", " ");
    }
}
