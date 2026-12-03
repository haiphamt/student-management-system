package com.example.smsbe.importdata;

import com.example.smsbe.core.StudentCode;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class StudentAccountWorkbook {
    private static final int MAX_ROWS = 20_000;
    private static final DateTimeFormatter VI_DATE = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final List<String> TEMPLATE_HEADERS = List.of("Mã học sinh", "Họ và tên", "Ngày sinh", "Lớp");

    public record Selection(List<Match> matches, List<RowIssue> issues) {}
    public record Match(int row, int studentId) {}
    public record RowIssue(int row, String message) {}
    public record RosterStudent(int studentId, String code, String name, LocalDate dob, String className) {}
    public record Credential(String code, String name, String className, String username, String password) {
        @Override
        public String toString() {
            return "Credential[username=" + username + "]";
        }
    }

    private enum Field {
        CODE("Mã học sinh"), NAME("Họ và tên"), DOB("Ngày sinh"), CLASS("Lớp"),
        YEAR("Năm học"), TERM("Học kỳ");

        private final String label;

        Field(String label) {
            this.label = label;
        }
    }

    private record Header(Map<Field, Integer> columns, boolean sourceCodeOnly) {
        boolean has(Field field) {
            return columns.containsKey(field);
        }

        boolean identifiesStudent() {
            return has(Field.CODE) || has(Field.NAME) && has(Field.DOB) && has(Field.CLASS);
        }
    }

    private record Identity(String name, LocalDate dob, String className) {}
    private record Placement(int row, String className) {}

    private StudentAccountWorkbook() {}

    public static byte[] template() {
        return writeWorkbook(workbook -> {
            Sheet sheet = workbook.createSheet(WorkbookInput.STUDENTS);
            writeHeader(workbook, sheet, TEMPLATE_HEADERS, 22, 31, 17, 18);
            var text = workbook.createCellStyle();
            text.setDataFormat(workbook.createDataFormat().getFormat("@"));
            sheet.setDefaultColumnStyle(0, text);
            sheet.setDefaultColumnStyle(3, text);
            Sheet guide = workbook.createSheet("Hướng dẫn");
            writeHeader(workbook, guide, List.of("Cấp tài khoản học sinh từ Excel"), 100);
            writeRow(guide.createRow(1), List.of("Điền dữ liệu từ dòng 2 ở trang Học sinh."));
            writeRow(guide.createRow(2), List.of("Dùng mã học sinh, ví dụ HS000001. Nếu thiếu mã, điền đủ họ và tên, ngày sinh và lớp."));
            writeRow(guide.createRow(3), List.of("Nhập ngày sinh theo dd/MM/yyyy. Dữ liệu được đối chiếu với danh sách của học kỳ đã chọn."));
        });
    }

    public static Selection match(MultipartFile file, List<RosterStudent> roster) {
        return match(file, roster, null, null);
    }

    public static Selection match(MultipartFile file, List<RosterStudent> roster, String schoolYear, Integer termNumber) {
        if (file.isEmpty() || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw badRequest("Chọn tệp Excel .xlsx hợp lệ.");
        }
        var formatter = new DataFormatter(Locale.ROOT);
        try (var stream = file.getInputStream(); var workbook = new XSSFWorkbook(stream)) {
            Sheet students = studentSheet(workbook, formatter);
            Header header = header(students, formatter);
            Sheet placements = workbook.getSheet(WorkbookInput.MEMBERSHIPS);
            List<RowIssue> issues = new ArrayList<>();
            Map<String, List<Placement>> classesByCode = null;
            if (placements != null && header.sourceCodeOnly() && !header.has(Field.CLASS)
                    && schoolYear != null && termNumber != null) {
                classesByCode = placements(placements, formatter, schoolYear, termNumber, issues);
            }
            checkSize(students);
            return select(students, header, formatter, roster, classesByCode, issues);
        } catch (IOException | EncryptedDocumentException | IllegalArgumentException | POIXMLException invalid) {
            throw badRequest("Không đọc được tệp Excel .xlsx. Kiểm tra định dạng và việc bảo vệ tệp.");
        }
    }

    private static Selection select(Sheet sheet, Header header, DataFormatter formatter, List<RosterStudent> roster,
                                    Map<String, List<Placement>> classesByCode, List<RowIssue> issues) {
        Map<String, Set<RosterStudent>> sources = new HashMap<>();
        Map<String, Set<RosterStudent>> systems = new HashMap<>();
        Map<Identity, Set<RosterStudent>> identities = new HashMap<>();
        for (RosterStudent student : roster) {
            add(systems, Integer.toString(student.studentId()), student);
            add(systems, codeKey(StudentCode.display(student.studentId())), student);
            if (student.code() != null && !student.code().isBlank()) {
                add(sources, codeKey(student.code()), student);
                if (StudentCode.generatedId(student.code()) == null) add(systems, codeKey(student.code()), student);
            }
            add(identities, identity(student.name(), student.dob(), student.className()), student);
        }
        List<Match> matches = new ArrayList<>();
        Set<Integer> selected = new HashSet<>();
        Set<String> workbookCodes = new HashSet<>();
        for (Row row : sheet) {
            if (row.getRowNum() == 0 || isBlank(row, header, formatter)) continue;
            int excelRow = row.getRowNum() + 1;
            try {
                String code = value(row, header, Field.CODE, formatter);
                String codeKey = codeKey(code);
                String className = value(row, header, Field.CLASS, formatter);
                if (classesByCode != null && !code.isBlank()) {
                    List<Placement> placements = classesByCode.get(codeKey);
                    if (placements == null) continue;
                    workbookCodes.add(codeKey);
                    className = placements.get(0).className();
                    for (Placement placement : placements) {
                        if (!placement.className().equals(className)) {
                            throw WorkbookInput.invalid("Mã học sinh có nhiều lớp trong trang Xếp lớp của học kỳ đã chọn.");
                        }
                    }
                }
                String name = value(row, header, Field.NAME, formatter);
                LocalDate dob = date(row, header, formatter);
                Integer generatedId = header.sourceCodeOnly() ? null : StudentCode.generatedId(code);
                if (generatedId != null) code = StudentCode.display(generatedId);
                RosterStudent student = identify(code, name, dob, className,
                        header.sourceCodeOnly() ? sources : systems, identities);
                if (!selected.add(student.studentId())) {
                    throw WorkbookInput.invalid("Học sinh đã xuất hiện ở một dòng trước trong tệp.");
                }
                matches.add(new Match(excelRow, student.studentId()));
            } catch (WorkbookInput.RowError invalid) {
                issues.add(new RowIssue(excelRow, invalid.getMessage()));
            }
        }
        if (classesByCode != null) {
            classesByCode.forEach((code, placements) -> {
                if (!workbookCodes.contains(code)) {
                    placements.forEach(placement -> issues.add(new RowIssue(placement.row(),
                            "Trang Xếp lớp: Mã học sinh chưa có trong trang Học sinh.")));
                }
            });
        }
        if (matches.isEmpty() && issues.isEmpty()) {
            issues.add(new RowIssue(1, "Tệp chưa có dữ liệu học sinh cho học kỳ đã chọn."));
        }
        return new Selection(List.copyOf(matches), List.copyOf(issues));
    }

    private static RosterStudent identify(String code, String name, LocalDate dob, String className,
                                           Map<String, Set<RosterStudent>> codes,
                                           Map<Identity, Set<RosterStudent>> identities) {
        if (code.length() > 100) throw WorkbookInput.invalid("Mã học sinh chỉ được tối đa 100 ký tự.");
        if (code.isBlank() && (name.isBlank() || dob == null || className.isBlank())) {
            throw WorkbookInput.invalid("Cần mã học sinh hoặc đủ họ và tên, ngày sinh và lớp.");
        }
        Set<RosterStudent> candidates = code.isBlank()
                ? identities.get(identity(name, dob, className))
                : codes.get(codeKey(code));
        if (candidates == null || candidates.isEmpty()) {
            throw WorkbookInput.invalid("Không tìm thấy học sinh trong danh sách của học kỳ đã chọn.");
        }
        if (candidates.size() != 1) {
            throw WorkbookInput.invalid("Thông tin khớp nhiều hồ sơ. Hãy dùng mã học sinh trên web để xác định đúng hồ sơ.");
        }
        RosterStudent student = candidates.iterator().next();
        if (!name.isBlank() && !nameKey(name).equals(nameKey(student.name()))) {
            throw WorkbookInput.invalid("Họ và tên khác hồ sơ của mã học sinh.");
        }
        if (dob != null && !dob.equals(student.dob())) {
            throw WorkbookInput.invalid("Ngày sinh khác hồ sơ của mã học sinh.");
        }
        if (!className.isBlank() && !nameKey(className).equals(nameKey(student.className()))) {
            throw WorkbookInput.invalid("Lớp khác danh sách của học kỳ đã chọn.");
        }
        return student;
    }

    private static Map<String, List<Placement>> placements(Sheet sheet, DataFormatter formatter, String schoolYear,
                                                            int termNumber, List<RowIssue> issues) {
        checkSize(sheet);
        Header header = header(sheet, formatter);
        if (!header.columns().keySet().containsAll(List.of(Field.CODE, Field.CLASS, Field.YEAR, Field.TERM))) {
            throw badRequest("Trang Xếp lớp cần có các cột Năm học, Học kỳ, Tên lớp và Mã học sinh nguồn.");
        }
        Map<String, List<Placement>> classes = new LinkedHashMap<>();
        for (Row row : sheet) {
            if (row.getRowNum() == 0) continue;
            try {
                String year = value(row, header, Field.YEAR, formatter);
                if (!nameKey(year).equals(nameKey(schoolYear))) continue;
                String term = value(row, header, Field.TERM, formatter);
                if (!WorkbookInput.textKey(term).replaceFirst("^hoc ky ", "").equals(Integer.toString(termNumber))) continue;
                String code = value(row, header, Field.CODE, formatter);
                String className = value(row, header, Field.CLASS, formatter);
                if (code.isBlank() || className.isBlank()) {
                    throw WorkbookInput.invalid("Trang Xếp lớp thiếu mã học sinh hoặc lớp.");
                }
                classes.computeIfAbsent(codeKey(code), ignored -> new ArrayList<>())
                        .add(new Placement(row.getRowNum() + 1, nameKey(className)));
            } catch (WorkbookInput.RowError invalid) {
                issues.add(new RowIssue(row.getRowNum() + 1, "Trang Xếp lớp: " + invalid.getMessage()));
            }
        }
        return classes;
    }

    private static Sheet studentSheet(XSSFWorkbook workbook, DataFormatter formatter) {
        Sheet students = workbook.getSheet(WorkbookInput.STUDENTS);
        if (students != null && header(students, formatter).identifiesStudent()) return students;
        if (students == null) {
            Sheet candidate = null;
            for (Sheet sheet : workbook) {
                if (WorkbookInput.SHEETS.contains(sheet.getSheetName()) || "Hướng dẫn".equals(sheet.getSheetName())
                        || !header(sheet, formatter).identifiesStudent()) continue;
                if (candidate != null) throw badRequest("Tệp có nhiều trang dữ liệu. Đặt tên Học sinh cho trang cần sử dụng.");
                candidate = sheet;
            }
            if (candidate != null) return candidate;
        }
        throw badRequest("Trang Học sinh cần có cột Mã học sinh hoặc đủ cột Họ và tên, Ngày sinh, Lớp.");
    }

    private static Header header(Sheet sheet, DataFormatter formatter) {
        var columns = new EnumMap<Field, Integer>(Field.class);
        Row row = sheet.getRow(0);
        boolean sourceCodeOnly = false;
        if (row != null) {
            for (var cell : row) {
                if (cell.getCellType() != CellType.STRING) continue;
                String label = WorkbookInput.textKey(formatter.formatCellValue(cell));
                Field field = switch (label) {
                    case "ma hoc sinh", "ma hoc sinh nguon", "mshs" -> Field.CODE;
                    case "ho va ten", "ho ten" -> Field.NAME;
                    case "ngay sinh" -> Field.DOB;
                    case "lop", "ten lop", "ma lop" -> Field.CLASS;
                    case "nam hoc" -> Field.YEAR;
                    case "hoc ky" -> Field.TERM;
                    default -> null;
                };
                if (field == null) continue;
                if (columns.putIfAbsent(field, cell.getColumnIndex()) != null) {
                    throw badRequest("Cột " + field.label + " xuất hiện nhiều lần trong trang " + sheet.getSheetName() + ".");
                }
                if (field == Field.CODE) sourceCodeOnly = label.equals("ma hoc sinh nguon");
            }
        }
        return new Header(columns, sourceCodeOnly);
    }

    private static void checkSize(Sheet sheet) {
        if (sheet.getPhysicalNumberOfRows() > MAX_ROWS + 1) {
            throw badRequest("Tệp nhập tối đa " + MAX_ROWS + " dòng dữ liệu trên mỗi trang.");
        }
    }

    private static boolean isBlank(Row row, Header header, DataFormatter formatter) {
        return header.columns().values().stream().allMatch(column -> {
            var cell = row.getCell(column);
            return cell == null || cell.getCellType() != CellType.FORMULA && formatter.formatCellValue(cell).isBlank();
        });
    }

    private static String value(Row row, Header header, Field field, DataFormatter formatter) {
        Integer column = header.columns().get(field);
        var cell = column == null ? null : row.getCell(column);
        if (cell == null) return "";
        if (cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.ERROR) {
            throw WorkbookInput.invalid(field.label + " cần là giá trị đã lưu, thay công thức hoặc ô lỗi bằng giá trị.");
        }
        if (field == Field.CODE && cell.getCellType() == CellType.NUMERIC
                && cell.getNumericCellValue() != Math.rint(cell.getNumericCellValue())) {
            throw WorkbookInput.invalid("Mã học sinh dạng số cần là số nguyên.");
        }
        return formatter.formatCellValue(cell).strip();
    }

    private static LocalDate date(Row row, Header header, DataFormatter formatter) {
        String input = value(row, header, Field.DOB, formatter);
        if (input.isBlank()) return null;
        var cell = row.getCell(header.columns().get(Field.DOB));
        try {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toLocalDate();
            }
            return input.contains("/") ? LocalDate.parse(input, VI_DATE) : LocalDate.parse(input);
        } catch (DateTimeException invalid) {
            throw WorkbookInput.invalid("Ngày sinh cần là ngày Excel hoặc ngày dạng dd/MM/yyyy, yyyy-MM-dd.");
        }
    }

    private static <K, V> void add(Map<K, Set<V>> map, K key, V value) {
        map.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(value);
    }

    private static Identity identity(String name, LocalDate dob, String className) {
        return new Identity(nameKey(name), dob, nameKey(className));
    }

    private static String nameKey(String input) {
        return codeKey(input).replaceAll("(?U)\\s+", " ").strip();
    }

    private static String codeKey(String input) {
        return input == null ? "" : Normalizer.normalize(input.strip(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public static byte[] handoff(List<Credential> rows) {
        return writeWorkbook(workbook -> {
            Map<String, List<Credential>> byClass = new LinkedHashMap<>();
            for (Credential credential : rows) {
                String className = credential.className();
                if (className == null || className.isBlank()) className = "Chưa xếp lớp";
                byClass.computeIfAbsent(className, ignored -> new ArrayList<>()).add(credential);
            }
            if (byClass.isEmpty()) byClass.put("Tài khoản học sinh", List.of());
            Set<String> names = new HashSet<>();
            byClass.forEach((className, credentials) -> {
                Sheet sheet = workbook.createSheet(sheetName(className, names));
                writeHeader(workbook, sheet, List.of("Mã học sinh", "Họ và tên", "Lớp",
                        "Tên đăng nhập", "Mật khẩu tạm thời"), 22, 31, 20, 39, 27);
                for (int index = 0; index < credentials.size(); index++) {
                    Credential entry = credentials.get(index);
                    String code = entry.code() == null ? "" : entry.code();
                    writeRow(sheet.createRow(index + 1), List.of(code, entry.name(), className, entry.username(), entry.password()));
                }
            });
        });
    }

    private static String sheetName(String className, Set<String> used) {
        String base = WorkbookUtil.createSafeSheetName(className.strip(), '_');
        if (base.isEmpty()) base = "Lớp";
        String name = base;
        for (int index = 2; !used.add(name.toLowerCase(Locale.ROOT)); index++) {
            String suffix = " (" + index + ")";
            String prefix = base.substring(0, Math.min(base.length(), 31 - suffix.length()));
            name = prefix + suffix;
        }
        return name;
    }

    private static void writeHeader(XSSFWorkbook workbook, Sheet sheet, List<String> values, int... widths) {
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

    private static void writeRow(Row row, List<String> values) {
        for (int index = 0; index < values.size(); index++) {
            row.createCell(index, CellType.STRING).setCellValue(values.get(index));
        }
    }

    private static byte[] writeWorkbook(Consumer<XSSFWorkbook> build) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            build.accept(workbook);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Không thể tạo tệp Excel.", failure);
        }
    }
}
