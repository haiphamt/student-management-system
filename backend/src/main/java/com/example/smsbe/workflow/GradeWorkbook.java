package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.core.StudentCode;
import com.example.smsbe.workflow.AcademicWorkflow.ScoreEdit;
import com.example.smsbe.workflow.AcademicWorkflow.ScoreEdits;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;
import static com.example.smsbe.workflow.AcademicWorkflow.conflict;

@Service
public class GradeWorkbook {
    public record Change(int row, String studentCode, String studentName, String column, BigDecimal oldScore, BigDecimal newScore) {}
    public record Issue(int row, String column, String message) {}
    public record Result(boolean canImport, String previewKey, List<Change> changes, List<Issue> issues, int updatedCount) {}

    private record Student(int id, String code, String name, BigDecimal average) {}
    private record GradeCell(BigDecimal score, int revision) {}
    private record GradeColumn(int id, String label, boolean locked, Set<Integer> eligible, Map<Integer, GradeCell> cells) {}
    private record Book(List<Student> students, List<GradeColumn> columns, boolean editable) {}
    private record DraftCell(int columnId, int studentId, int revision, Change change) {}

    private static final String GRADE_SHEET = "Bảng điểm";
    private static final String SCOPE_SHEET = "Phạm vi";
    private static final int MAX_ROWS = 200;
    private static final int MAX_ISSUES = 50;
    private static final long MAX_BYTES = 2 * 1024 * 1024;
    private static final GradeCell EMPTY_CELL = new GradeCell(null, 0);

    private final AcademicWorkflow grades;
    private final Access access;

    public GradeWorkbook(AcademicWorkflow grades, Access access) {
        this.grades = grades;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public byte[] export(int classId, int subjectId) {
        Book book = load(classId, subjectId);
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(GRADE_SHEET);
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("MSHS");
            header.createCell(1).setCellValue("Họ và tên");
            for (int i = 0; i < book.columns().size(); i++) {
                header.createCell(i + 2).setCellValue(book.columns().get(i).label());
            }
            header.createCell(book.columns().size() + 2).setCellValue("Điểm TB");
            var style = workbook.createCellStyle();
            var font = workbook.createFont();
            font.setBold(true);
            style.setFont(font);
            header.forEach(cell -> cell.setCellStyle(style));
            sheet.setColumnWidth(0, 15 * 256);
            sheet.setColumnWidth(1, 28 * 256);
            for (Cell cell : header) {
                if (cell.getColumnIndex() > 1) sheet.setColumnWidth(cell.getColumnIndex(), 19 * 256);
            }
            sheet.createFreezePane(2, 1);
            for (int i = 0; i < book.students().size(); i++) {
                Student student = book.students().get(i);
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue(student.code());
                row.createCell(1).setCellValue(student.name());
                for (int col = 0; col < book.columns().size(); col++) {
                    GradeCell existing = book.columns().get(col).cells().get(student.id());
                    if (existing != null) row.createCell(col + 2).setCellValue(existing.score().doubleValue());
                }
                if (student.average() != null) row.createCell(book.columns().size() + 2).setCellValue(student.average().doubleValue());
            }
            Row scope = workbook.createSheet(SCOPE_SHEET).createRow(0);
            scope.createCell(0).setCellValue(Integer.toString(classId));
            scope.createCell(1).setCellValue(Integer.toString(subjectId));
            workbook.setSheetHidden(1, true);
            workbook.write(bytes);
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Không xuất được bảng điểm Excel.", failure);
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result importFile(int classId, int subjectId, MultipartFile file, String previewKey) {
        var actor = access.require("GRADE_WRITE");
        validateUpload(file);
        access.requireTeaching(actor, classId, subjectId);
        if (previewKey != null) grades.semester(grades.scope(classId, subjectId), true);
        Book book = load(classId, subjectId);
        if (!book.editable()) throw conflict("Chỉ nhập điểm Excel trong học kỳ đang mở và còn hạn nhập điểm.");
        grades.requireNumericSubject(subjectId);

        List<Issue> issues = new ArrayList<>();
        List<DraftCell> cells = read(file, book, classId, subjectId, issues);
        List<Change> changes = cells.stream().map(DraftCell::change).toList();
        boolean canImport = issues.isEmpty() && !cells.isEmpty();
        String key = canImport ? previewKey(actor.id(), classId, subjectId, cells) : null;
        if (previewKey == null) return new Result(canImport, key, changes, issues, 0);
        if (!canImport || !Objects.equals(previewKey, key)) {
            throw conflict("Tệp hoặc bảng điểm đã thay đổi. Hãy xem trước lại trước khi xác nhận.");
        }

        Map<Integer, List<ScoreEdit>> byColumn = new TreeMap<>();
        for (DraftCell cell : cells) {
            byColumn.computeIfAbsent(cell.columnId(), ignored -> new ArrayList<>())
                    .add(new ScoreEdit(cell.studentId(), cell.change().newScore()));
        }
        byColumn.forEach((id, edits) -> grades.draft(id, new ScoreEdits(edits)));
        return new Result(false, null, changes, List.of(), changes.size());
    }

    private static void validateUpload(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (file.isEmpty() || file.getSize() > MAX_BYTES || name == null || !name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw bad("Chọn tệp .xlsx có dung lượng tối đa 2 MB.");
        }
    }

    private Book load(int classId, int subjectId) {
        var data = grades.gradebook(classId, subjectId);
        var students = rows(data, "students").stream().map(row ->
                new Student(integer(row, "id"), (String) row.get("studentCode"), (String) row.get("name"), (BigDecimal) row.get("subjectAverage"))).toList();
        var source = rows(data, "columns");
        Map<String, Integer> labelCounts = new HashMap<>();
        for (var row : source) labelCounts.merge(key(label(row)), 1, Integer::sum);
        var columns = new ArrayList<GradeColumn>();
        for (var row : source) {
            int id = integer(row, "id");
            String label = label(row);
            if (labelCounts.get(key(label)) > 1) label += " [#" + id + "]";
            Map<Integer, GradeCell> cells = new HashMap<>();
            for (var entry : rows(row, "entries")) {
                cells.put(integer(entry, "studentId"), new GradeCell((BigDecimal) entry.get("score"), integer(entry, "revision")));
            }
            @SuppressWarnings("unchecked")
            var eligible = (List<Integer>) row.get("eligibleStudentIds");
            columns.add(new GradeColumn(id, label, row.get("lockedAt") != null, Set.copyOf(eligible), cells));
        }
        return new Book(students, columns, Boolean.TRUE.equals(data.get("entryOpen")));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> data, String key) {
        return (List<Map<String, Object>>) data.get(key);
    }

    private static String label(Map<String, Object> row) {
        String type = (String) row.get("typeName");
        return ("Thường xuyên".equals(type) ? "TX" : type) + " " + integer(row, "columnNo");
    }

    private static int integer(Map<String, Object> map, String key) {
        return ((Number) map.get(key)).intValue();
    }

    private static List<DraftCell> read(MultipartFile file, Book book, int classId, int subjectId, List<Issue> issues) {
        try (var stream = file.getInputStream(); var workbook = new XSSFWorkbook(stream)) {
            Sheet scope = workbook.getSheet(SCOPE_SHEET);
            if (scope != null && !scopeMatches(scope, classId, subjectId)) {
                issues.add(new Issue(0, "", "Tệp được xuất từ lớp hoặc môn khác. Hãy chọn đúng bảng điểm."));
                return List.of();
            }
            Sheet sheet = workbook.getSheet(GRADE_SHEET);
            if (sheet == null && workbook.getNumberOfSheets() > 0) sheet = workbook.getSheetAt(0);
            if (sheet == null || sheet.getRow(0) == null) {
                issues.add(new Issue(1, "", "Dòng đầu cần có MSHS và ít nhất một cột điểm trong bảng điểm."));
                return List.of();
            }
            if (sheet.getPhysicalNumberOfRows() > MAX_ROWS + 1) {
                issues.add(new Issue(0, "", "Tệp chỉ được có tối đa " + MAX_ROWS + " dòng học sinh."));
                return List.of();
            }
            return parseSheet(sheet, book, issues);
        } catch (IOException | IllegalArgumentException | org.apache.poi.ooxml.POIXMLException failure) {
            throw bad("Không đọc được tệp Excel. Hãy lưu lại dưới định dạng .xlsx và thử lại.");
        }
    }

    private static boolean scopeMatches(Sheet sheet, int classId, int subjectId) {
        Row row = sheet.getRow(0);
        return row != null && Integer.toString(classId).equals(asText(row.getCell(0)))
                && Integer.toString(subjectId).equals(asText(row.getCell(1)));
    }

    private static List<DraftCell> parseSheet(Sheet sheet, Book book, List<Issue> issues) {
        Map<String, GradeColumn> labels = new HashMap<>();
        for (GradeColumn column : book.columns()) labels.put(key(column.label()), column);
        Map<Integer, GradeColumn> selectedColumns = new LinkedHashMap<>();
        Set<String> seenLabels = new HashSet<>();
        int codeColumn = -1;
        for (Cell cell : sheet.getRow(0)) {
            int index = cell.getColumnIndex();
            if (blank(cell)) continue;
            String label = key(asText(cell));
            if ("mã học sinh".equals(label)) label = "mshs";
            if (!seenLabels.add(label)) {
                issue(issues, 1, index, "Tên cột bị trùng.");
            } else if ("mshs".equals(label)) {
                codeColumn = index;
            } else if (labels.containsKey(label)) {
                selectedColumns.put(index, labels.get(label));
            } else if (!Set.of("họ và tên", "họ tên", "điểm tb", "điểm trung bình").contains(label)) {
                issue(issues, 1, index, "Tên cột không khớp với bảng điểm. Hãy tải bảng điểm Excel để xem đúng tên cột.");
            }
        }
        if (codeColumn < 0) issues.add(new Issue(1, "", "Thiếu cột MSHS."));
        if (selectedColumns.isEmpty()) issues.add(new Issue(1, "", "Thêm ít nhất một cột điểm có tên khớp với bảng điểm."));
        if (!issues.isEmpty()) return List.of();

        Map<Integer, Student> students = new HashMap<>();
        for (Student student : book.students()) students.put(student.id(), student);
        Set<Integer> seenStudents = new HashSet<>();
        List<DraftCell> cells = new ArrayList<>();
        for (Row row : sheet) {
            if (issues.size() >= MAX_ISSUES) break;
            if (row.getRowNum() == 0 || empty(row)) continue;
            int excelRow = row.getRowNum() + 1;
            Integer id = StudentCode.generatedId(asText(row.getCell(codeColumn)));
            Student student = students.get(id);
            if (student == null) {
                issue(issues, excelRow, codeColumn, "MSHS phải là mã của học sinh trong lớp đã chọn.");
            } else if (!seenStudents.add(id)) {
                issue(issues, excelRow, codeColumn, "MSHS xuất hiện nhiều hơn một lần trong tệp.");
            } else {
                for (Cell cell : row) {
                    if (blank(sheet.getRow(0).getCell(cell.getColumnIndex())) && !blank(cell)) {
                        issue(issues, excelRow, cell.getColumnIndex(), "Ô có dữ liệu nhưng chưa có tên cột.");
                    }
                }
                for (var item : selectedColumns.entrySet()) {
                    addChange(row.getCell(item.getKey()), excelRow, item.getKey(), student, item.getValue(), cells, issues);
                }
            }
        }
        return cells;
    }

    private static void addChange(Cell cell, int row, int index, Student student, GradeColumn column, List<DraftCell> cells, List<Issue> issues) {
        if (blank(cell)) return;
        BigDecimal score = score(cell);
        if (score == null) {
            issue(issues, row, index, "Nhập điểm dạng số từ 0 đến 10, tối đa 2 chữ số thập phân. Công thức cần được chuyển thành giá trị.");
            return;
        }
        GradeCell old = column.cells().getOrDefault(student.id(), EMPTY_CELL);
        if (old.score() != null && old.score().compareTo(score) == 0) return;
        if (column.locked()) {
            issue(issues, row, index, "Cột điểm đã chốt. Hãy dùng chức năng đề nghị sửa điểm.");
        } else if (!column.eligible().contains(student.id())) {
            issue(issues, row, index, "Học sinh không thuộc lớp vào ngày kiểm tra của cột này.");
        } else {
            cells.add(new DraftCell(column.id(), student.id(), old.revision(),
                    new Change(row, student.code(), student.name(), column.label(), old.score(), score)));
        }
    }

    private static BigDecimal score(Cell cell) {
        String raw = switch (cell.getCellType()) {
            case NUMERIC -> DateUtil.isCellDateFormatted(cell) ? "" : ((XSSFCell) cell).getRawValue();
            case STRING -> asText(cell).replace(',', '.');
            default -> "";
        };
        if (raw == null || raw.length() > 32) return null;
        try {
            BigDecimal value = new BigDecimal(raw).stripTrailingZeros();
            return value.signum() >= 0 && value.compareTo(BigDecimal.TEN) <= 0 && value.scale() <= 2 ? value : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static boolean empty(Row row) {
        for (Cell cell : row) if (!blank(cell)) return false;
        return true;
    }

    private static boolean blank(Cell cell) {
        return cell == null || cell.getCellType() == CellType.BLANK
                || (cell.getCellType() == CellType.STRING && asText(cell).isEmpty());
    }

    private static String asText(Cell cell) {
        return cell != null && cell.getCellType() == CellType.STRING ? cell.getStringCellValue().strip() : "";
    }

    private static String key(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static void issue(List<Issue> issues, int row, int column, String message) {
        if (issues.size() < MAX_ISSUES) issues.add(new Issue(row, CellReference.convertNumToColString(column), message));
    }

    private static String previewKey(int actorId, int classId, int subjectId, List<DraftCell> cells) {
        var state = new StringBuilder().append(actorId).append('/').append(classId).append('/').append(subjectId);
        for (DraftCell cell : cells) {
            Change change = cell.change();
            state.append(';').append(change.row()).append(',').append(cell.columnId()).append(',').append(cell.studentId())
                    .append(',').append(cell.revision()).append(',').append(change.oldScore()).append(',').append(change.newScore());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(state.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
