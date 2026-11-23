package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/class")
public class RosterController {
    private static final int MAX_IMPORT_ROWS=500;
    private static final String CLASS_SQL="""
            SELECT c.id,c.semester_id,c.name,g.id AS grade_id,g.grade,s.term
            FROM class_term c JOIN grade g ON g.id=c.grade_id JOIN semester s ON s.id=c.semester_id
            """;

    record ClassLink(int id,int semesterId,String name,SchoolController.Grade grade,int term) {}
    record Detail(int id,StudentsController.Student student,boolean isAvailable) {}
    record Roster(int id,SchoolController.ClassInfo aclass,List<Detail> classDetail,String term) {}
    record InputRow(int row,Integer studentId,String error) {}
    record PreviewRow(int row,Integer studentId,String name,String error) {}
    record Preview(List<PreviewRow> rows,List<Integer> studentIds,boolean valid) {}
    record Confirm(List<Integer> studentIds) {}
    record CloneRequest(int sourceClassId,int sourceTerm,int targetClassId,int targetTerm,Boolean isOverride) {}

    private final JdbcTemplate db;
    private final Access access;

    public RosterController(JdbcTemplate db,Access access) { this.db=db;this.access=access; }

    @GetMapping("/{classId}/terms/{term}")
    ResponseWrapper<Roster> read(@PathVariable int classId,@PathVariable int term) {
        var actor=access.require("ROSTER_VIEW");
        ClassLink link=resolve(classId,term);
        access.requireClass(actor,link.id());
        return data(roster(link));
    }

    @PostMapping("/{classId}/terms/{term}/students/{studentId}")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<Roster> add(@PathVariable int classId,@PathVariable int term,@PathVariable int studentId) {
        writeAllowed();
        ClassLink link=resolve(classId,term);
        var semester=editable(link,true);
        apply(link,semester,List.of(new InputRow(1,studentId,null)),false,false);
        return data(roster(link));
    }

    @DeleteMapping("/classDetails/{classDetailId}")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<Roster> remove(@PathVariable int classDetailId) {
        writeAllowed();
        Integer classId=one(db,"SELECT class_term_id FROM class_detail WHERE id=? AND valid_to IS NULL",
                (r,n)->r.getInt(1),"phân lớp",classDetailId);
        ClassLink link=linked(classId);
        editable(link,true);
        Integer student=one(db,"SELECT student_id FROM class_detail WHERE id=? AND valid_to IS NULL FOR UPDATE",
                (r,n)->r.getInt(1),"phân lớp",classDetailId);
        cannotRemoveIfScored(link.id(),List.of(student));
        db.update("DELETE FROM class_detail WHERE id=?",classDetailId);
        return data(roster(link));
    }

    @PostMapping(value="/{classId}/terms/{term}/import/preview",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseWrapper<Preview> previewExcel(@PathVariable int classId,@PathVariable int term,@RequestParam MultipartFile file) {
        writeAllowed();
        ClassLink link=resolve(classId,term);
        var semester=editable(link,false);
        return data(preview(link,semester,parse(file),false,false));
    }

    @PostMapping("/{classId}/terms/{term}/import/confirm")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<Roster> confirmExcel(@PathVariable int classId,@PathVariable int term,@RequestBody Confirm body) {
        writeAllowed();
        ClassLink link=resolve(classId,term);
        var semester=editable(link,true);
        apply(link,semester,ids(body.studentIds()),false,false);
        return data(roster(link));
    }

    @PostMapping("/clone/preview")
    ResponseWrapper<Preview> previewClone(@RequestBody CloneRequest body) {
        writeAllowed();
        ClassLink source=resolve(body.sourceClassId(),body.sourceTerm());
        ClassLink target=cloneTarget(body,source);
        var semester=editable(target,false);
        boolean override=Boolean.TRUE.equals(body.isOverride());
        var sourceRows=ids(activeIds(source.id()));
        if (override) cannotRemoveIfScored(target.id(),omittedIds(target,sourceRows));
        return data(preview(target,semester,sourceRows,true,override));
    }

    @PostMapping("/clone")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<Roster> cloneRoster(@RequestBody CloneRequest body) {
        writeAllowed();
        ClassLink source=resolve(body.sourceClassId(),body.sourceTerm());
        ClassLink target=cloneTarget(body,source);
        // Acquire semester locks in a fixed order for simultaneous copies in opposite directions.
        int min=Math.min(source.semesterId(),target.semesterId());
        int max=Math.max(source.semesterId(),target.semesterId());
        SchoolController.findSemester(db,min,true);
        SchoolController.findSemester(db,max,true);
        var semester=editable(target,false);
        boolean override=Boolean.TRUE.equals(body.isOverride());
        apply(target,semester,ids(activeIds(source.id())),true,override);
        return data(roster(target));
    }

    private void writeAllowed() {
        access.requireStaff("ROSTER_WRITE");
    }

    private ClassLink cloneTarget(CloneRequest body,ClassLink from) {
        ClassLink target=resolve(body.targetClassId(),body.targetTerm());
        if (from.semesterId()==target.semesterId()) throw bad("Chỉ sao chép danh sách sang học kỳ khác.");
        return target;
    }

    private SchoolController.Semester editable(ClassLink link,boolean lock) {
        var semester=SchoolController.findSemester(db,link.semesterId(),lock);
        SchoolController.requireEditable(semester);
        if (LocalDate.now().isAfter(semester.endDate())) throw conflict("Học kỳ đã qua ngày kết thúc.");
        // Recheck after taking the semester lock to coordinate with year/class configuration writes.
        if (lock) linked(link.id());
        return semester;
    }

    private List<InputRow> ids(List<Integer> values) {
        if (values==null||values.isEmpty()||values.size()>MAX_IMPORT_ROWS) {
            throw bad("Danh sách phải có từ 1 đến " + MAX_IMPORT_ROWS + " học sinh.");
        }
        var items=new ArrayList<InputRow>();
        for (int i=0;i<values.size();i++) items.add(new InputRow(i+1,values.get(i),null));
        return items;
    }

    private Preview preview(ClassLink target,SchoolController.Semester semester,List<InputRow> inputs,
                            boolean allowExisting,boolean override) {
        if (inputs.isEmpty()) throw bad("Danh sách học sinh trống.");
        Set<Integer> current=new HashSet<>(activeIds(target.id()));
        Set<Integer> incoming=new HashSet<>();
        var results=new ArrayList<PreviewRow>();
        var additions=new ArrayList<Integer>();
        int occupied=override ? (int)inputs.stream().map(InputRow::studentId).filter(Objects::nonNull)
                .filter(current::contains).distinct().count() : current.size();
        for (InputRow input:inputs) {
            Integer id=input.studentId();
            String error=input.error();
            String name=null;
            if (error==null) {
                var students=id==null||id<1?List.<StudentsController.Student>of():db.query(
                        "SELECT * FROM student WHERE id=? AND deleted_at IS NULL",StudentsController.STUDENT,id);
                if (students.isEmpty()) error="Không tìm thấy mã học sinh.";
                else {
                    var student=students.get(0);
                    name=student.name();
                    if (!incoming.add(id)) error="Mã học sinh bị trùng trong danh sách.";
                    else if (!"ACTIVE".equals(student.status())) error="Học sinh đang ngừng hoạt động.";
                    else if (student.admittedOn().isAfter(semester.endDate())) error="Học sinh được tiếp nhận sau học kỳ này.";
                    else if (current.contains(id)) {
                        if (!allowExisting) error="Học sinh đã có trong lớp này.";
                    } else if (db.queryForObject("""
                            SELECT COUNT(*) FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                            WHERE c.semester_id=? AND d.student_id=?
                            """,Integer.class,target.semesterId(),id)>0) {
                        error="Học sinh đã được phân lớp trong học kỳ đích.";
                    } else if (occupied+additions.size()>=semester.maxClassSize()) error="Vượt sĩ số tối đa của lớp.";
                    else additions.add(id);
                }
            }
            results.add(new PreviewRow(input.row(),id,name,error));
        }
        return new Preview(results,additions,results.stream().allMatch(row->row.error()==null));
    }

    private void apply(ClassLink target,SchoolController.Semester semester,List<InputRow> rows,
                       boolean allowExisting,boolean override) {
        rows.stream().map(InputRow::studentId).filter(Objects::nonNull).filter(i->i>0).distinct().sorted().forEach(id ->
                db.queryForList("SELECT id FROM student WHERE id=? FOR UPDATE",id));
        Preview checked=preview(target,semester,rows,allowExisting,override);
        if (!checked.valid()) {
            var invalid=checked.rows().stream().filter(row->row.error()!=null).findFirst().orElseThrow();
            throw conflict("Dòng " + invalid.row() + ": " + invalid.error());
        }
        if (override) {
            List<Integer> removals=omittedIds(target,rows);
            cannotRemoveIfScored(target.id(),removals);
            if (!removals.isEmpty()) db.batchUpdate("DELETE FROM class_detail WHERE class_term_id=? AND student_id=? AND valid_to IS NULL",
                    removals.stream().map(id->new Object[]{target.id(),id}).toList());
        }
        LocalDate today=LocalDate.now();
        LocalDateTime validFrom=(today.isBefore(semester.startDate())?semester.startDate():today).atStartOfDay();
        if (!checked.studentIds().isEmpty()) db.batchUpdate("INSERT INTO class_detail(class_term_id,student_id,valid_from) VALUES (?,?,?)",
                checked.studentIds().stream().map(id->new Object[]{target.id(),id,validFrom}).toList());
    }

    private List<Integer> omittedIds(ClassLink target,List<InputRow> sourceRows) {
        Set<Integer> preserve=new HashSet<>(sourceRows.stream().map(InputRow::studentId).toList());
        return activeIds(target.id()).stream().filter(id->!preserve.contains(id)).toList();
    }

    private void cannotRemoveIfScored(int classId,List<Integer> removals) {
        for (Integer id:removals) {
            if (db.queryForObject("""
                    SELECT COUNT(*) FROM score_entry e JOIN score_sheet s ON s.id=e.score_sheet_id
                    WHERE s.class_term_id=? AND e.student_id=?
                    """,Integer.class,classId,id)>0) throw conflict("Không thể xóa phân lớp đã có điểm.");
        }
    }

    private List<Integer> activeIds(int classId) {
        return integers(db,"SELECT student_id FROM class_detail WHERE class_term_id=? AND valid_to IS NULL ORDER BY id",classId);
    }

    private ClassLink resolve(int id,int term) {
        if (term<1||term>2) throw bad("Học kỳ phải là 1 hoặc 2.");
        return one(db,CLASS_SQL+"""
                JOIN class_term anchor ON anchor.id=? AND anchor.grade_id=c.grade_id AND anchor.name=c.name
                JOIN semester base ON base.id=anchor.semester_id AND base.school_year_id=s.school_year_id
                WHERE s.term=?
                """,RosterController::mapped,"lớp trong học kỳ đã chọn",id,term-1);
    }

    private ClassLink linked(int id) {
        return one(db,CLASS_SQL+" WHERE c.id=?",RosterController::mapped,"lớp",id);
    }

    private static ClassLink mapped(java.sql.ResultSet r,int index) throws java.sql.SQLException {
        return new ClassLink(r.getInt("id"),r.getInt("semester_id"),r.getString("name"),
                new SchoolController.Grade(r.getInt("grade_id"),r.getInt("grade")),r.getInt("term")+1);
    }

    private Roster roster(ClassLink link) {
        var details=db.query("""
                SELECT s.*,d.id AS detail_id,d.valid_to FROM class_detail d JOIN student s ON s.id=d.student_id
                WHERE d.class_term_id=? AND s.deleted_at IS NULL ORDER BY s.name,s.id
                """,(r,n)->new Detail(r.getInt("detail_id"),StudentsController.STUDENT.mapRow(r,n),r.getTimestamp("valid_to")==null),link.id());
        return new Roster(link.id(),new SchoolController.ClassInfo(link.id(),link.grade(),link.name(),
                (int)details.stream().filter(Detail::isAvailable).count()),details,"_"+link.term());
    }

    private List<InputRow> parse(MultipartFile file) {
        if (file==null||file.isEmpty()||file.getSize()>2L*1024*1024) throw bad("Chọn tệp Excel khác rỗng, tối đa 2 MB.");
        String fileName=file.getOriginalFilename();
        if (fileName==null||!fileName.toLowerCase(Locale.ROOT).matches(".*\\.(xlsx|xls)$")) throw bad("Chỉ chấp nhận tệp .xlsx hoặc .xls.");
        try (var stream=file.getInputStream();var workbook=WorkbookFactory.create(stream)) {
            if (workbook.getNumberOfSheets()==0) throw bad("Tệp Excel không có bảng tính.");
            var sheet=workbook.getSheetAt(0);
            Row title=sheet.getRow(sheet.getFirstRowNum());
            var formatter=new DataFormatter(Locale.ROOT);
            int column=-1;
            if (title!=null) {
                for (var cell:title) {
                    String key=Normalizer.normalize(formatter.formatCellValue(cell),Normalizer.Form.NFD)
                            .toLowerCase(Locale.ROOT).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]", "");
                    if (Set.of("mshs","mahocsinh","mahocsinhnguon","studentid").contains(key)) { column=cell.getColumnIndex();break; }
                }
            }
            if (column<0) throw bad("Dòng tiêu đề cần cột Mã học sinh, MSHS hoặc student_id.");
            if (sheet.getLastRowNum()-sheet.getFirstRowNum()>MAX_IMPORT_ROWS) throw bad("Tệp chỉ được có tối đa 500 dòng dữ liệu.");
            var inputs=new ArrayList<InputRow>();
            for (int i=sheet.getFirstRowNum()+1;i<=sheet.getLastRowNum();i++) {
                Row row=sheet.getRow(i);
                if (row==null||!row.iterator().hasNext()) continue;
                boolean hasContent=false;
                for (var cell:row) if (!formatter.formatCellValue(cell).isBlank()) { hasContent=true;break; }
                if (!hasContent) continue;
                String code=formatter.formatCellValue(row.getCell(column)).trim();
                if (code.isBlank() || code.length()>100) {
                    inputs.add(new InputRow(i+1,null,"Mã học sinh không hợp lệ."));
                    continue;
                }
                var sourceIds=db.queryForList(
                        "SELECT id FROM student WHERE source_code=? AND deleted_at IS NULL",Integer.class,code);
                if (!sourceIds.isEmpty()) {
                    inputs.add(new InputRow(i+1,sourceIds.get(0),null));
                    continue;
                }
                try {
                    int id=Integer.parseInt(code);
                    if (id<1) throw new NumberFormatException();
                    inputs.add(new InputRow(i+1,id,null));
                } catch (NumberFormatException failure) {
                    inputs.add(new InputRow(i+1,null,"Không tìm thấy mã học sinh."));
                }
            }
            if (inputs.isEmpty()) throw bad("Tệp Excel không có dòng học sinh.");
            return inputs;
        } catch (IOException | IllegalArgumentException failure) {
            throw bad("Không đọc được bảng tính. Vui lòng kiểm tra định dạng tệp Excel.");
        }
    }
}
