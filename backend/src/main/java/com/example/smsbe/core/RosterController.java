package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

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
    record Detail(int id,StudentsController.Student student,boolean isAvailable,String removalBlocked) {}
    record Roster(int id,SchoolController.ClassInfo aclass,List<Detail> classDetail,String term) {}
    record InputRow(int row,Integer studentId,String error) {}
    record PreviewRow(int row,Integer studentId,String studentCode,String name,String error) {}
    record Preview(List<PreviewRow> rows,List<Integer> studentIds,boolean valid) {}
    record Confirm(List<Integer> studentIds) {}
    record MultiRosterRow(int row,String studentCode,String name,String className,String error) {}
    record MultiRosterPreview(List<MultiRosterRow> rows,boolean valid) {}
    private record WorkbookRow(int row,String code,String className) {}
    record CloneRequest(int sourceClassId,int sourceTerm,int targetClassId,int targetTerm,Boolean isOverride) {}
    record PromotionStudent(int studentId,String studentCode,String name,boolean active,Integer assignedClassId,String assignedClass) {}
    record PromotionPlan(String schoolYear,String sourceClass,String suggestedClass,Integer suggestedClassId,
                         String targetIssue,List<ClassLink> classes,List<PromotionStudent> students) {}
    record PromotionChoice(int studentId,int classId) {}
    record PromotionRequest(List<PromotionChoice> rows) {}
    record PromotionIssue(int studentId,String message) {}
    record PromotionCheck(List<PromotionIssue> issues,int additions) {}
    private record PromotionScope(ClassLink source,String nextYear,SchoolController.Semester semester) {}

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
        requireRemovable(link.id(),List.of(student));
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

    @GetMapping("/roster-import/template")
    ResponseEntity<byte[]> multiRosterTemplate() throws IOException {
        writeAllowed();
        return DirectoryWorkbook.download("Mau_xep_nhieu_lop.xlsx",DirectoryWorkbook.rosterTemplate());
    }

    @PostMapping(value="/roster-import/preview",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional(readOnly=true)
    ResponseWrapper<MultiRosterPreview> previewMultiRoster(@RequestParam int semesterId,@RequestParam MultipartFile file) {
        writeAllowed();
        return data(multiRoster(semesterId,readWorkbook(file,true),false));
    }

    @PostMapping(value="/roster-import/confirm",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<MultiRosterPreview> confirmMultiRoster(@RequestParam int semesterId,@RequestParam MultipartFile file) {
        writeAllowed();
        return data(multiRoster(semesterId,readWorkbook(file,true),true));
    }

    private MultiRosterPreview multiRoster(int semesterId,List<WorkbookRow> workbook,boolean save) {
        var semester=editableSemester(semesterId,save);
        var classes=new HashMap<String,ClassLink>();
        db.query(CLASS_SQL+" WHERE c.semester_id=?",RosterController::mapped,semesterId)
                .forEach(room->classes.put(room.name().toLowerCase(Locale.ROOT),room));
        var seen=new HashSet<Integer>();
        var groups=new LinkedHashMap<ClassLink,List<InputRow>>();
        var rows=new TreeMap<Integer,MultiRosterRow>();
        for (var line:workbook) {
            var input=resolveWorkbookStudent(line);
            var room=classes.get(line.className().toLowerCase(Locale.ROOT));
            String error=input.error();
            if (error==null && !seen.add(input.studentId())) error="Mã học sinh bị trùng trong tệp.";
            if (error==null && room==null) error="Lớp không tồn tại trong học kỳ đã chọn.";
            if (error==null) groups.computeIfAbsent(room,key->new ArrayList<>()).add(input);
            rows.put(line.row(),new MultiRosterRow(line.row(),line.code(),null,line.className(),error));
        }
        if (save) lockStudents(seen);
        var additions=new LinkedHashMap<ClassLink,List<Integer>>();
        groups.forEach((room,inputs)->{
            var checked=preview(room,semester,inputs,false,false);
            additions.put(room,checked.studentIds());
            for (var row:checked.rows()) {
                var code=row.studentCode()==null?rows.get(row.row()).studentCode():row.studentCode();
                rows.put(row.row(),new MultiRosterRow(row.row(),code,row.name(),room.name(),row.error()));
            }
        });
        boolean valid=rows.values().stream().allMatch(row->row.error()==null);
        if (save && valid) additions.forEach((room,ids)->insertRoster(room,semester,ids));
        return new MultiRosterPreview(List.copyOf(rows.values()),valid);
    }

    @PostMapping("/clone/preview")
    ResponseWrapper<Preview> previewClone(@RequestBody CloneRequest body) {
        writeAllowed();
        ClassLink source=resolve(body.sourceClassId(),body.sourceTerm());
        ClassLink target=cloneTarget(body,source);
        var semester=editable(target,false);
        boolean override=Boolean.TRUE.equals(body.isOverride());
        var sourceRows=ids(activeIds(source.id()));
        if (override) requireRemovable(target.id(),omittedIds(target,sourceRows));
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

    @GetMapping("/{classId}/promotion")
    @Transactional(readOnly=true)
    ResponseWrapper<PromotionPlan> promotion(@PathVariable int classId) {
        writeAllowed();
        return data(promotionPlan(promotionScope(classId,false)));
    }

    @PostMapping("/{classId}/promotion/preview")
    @Transactional(readOnly=true)
    ResponseWrapper<PromotionCheck> previewPromotion(@PathVariable int classId,@RequestBody PromotionRequest body) {
        writeAllowed();
        var scope=promotionScope(classId,false);
        var groups=promotionGroups(promotionPlan(scope),body);
        return data(checkPromotion(scope,groups));
    }

    @PostMapping("/{classId}/promotion")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<PromotionCheck> confirmPromotion(@PathVariable int classId,@RequestBody PromotionRequest body) {
        writeAllowed();
        // Share the destination semester lock with roster imports, manual placements and copies.
        var scope=promotionScope(classId,true);
        var groups=promotionGroups(promotionPlan(scope),body);
        var checked=checkPromotion(scope,groups);
        if (checked.issues().isEmpty()) {
            groups.forEach((target,rows)->apply(target,scope.semester(),rows,true,false));
        }
        return data(checked);
    }

    private PromotionScope promotionScope(int classId,boolean lock) {
        var source=linked(classId);
        if (source.term()!=2 || source.grade().grade()>=12) throw bad("Chọn lớp khối 10 hoặc 11 của học kỳ II.");
        if (lock) SchoolController.findSemester(db,source.semesterId(),true);
        if (db.queryForObject("SELECT COUNT(*) FROM year_assessment_decision WHERE class_term_id=?",Integer.class,classId)==0) {
            throw conflict("Cần xác nhận kết quả cuối năm của lớp trước khi xếp lớp năm sau.");
        }
        var schoolYear=one(db,"SELECT y.year FROM semester s JOIN school_year y ON y.id=s.school_year_id WHERE s.id=?",
                (r,n)->r.getString(1),"năm học",source.semesterId());
        if (!schoolYear.matches("[0-9]{4}-[0-9]{4}")) throw bad("Tên năm học không đúng định dạng để xác định năm học kế tiếp.");
        int nextStart=Integer.parseInt(schoolYear.substring(5));
        String nextYear=nextStart+"-"+(nextStart+1);
        var destination=db.queryForList("""
                SELECT s.id FROM semester s JOIN school_year y ON y.id=s.school_year_id WHERE y.year=? AND s.term=0
                """,Integer.class,nextYear).stream().findFirst()
                .map(id->SchoolController.findSemester(db,id,lock)).orElse(null);
        return new PromotionScope(source,nextYear,destination);
    }

    private PromotionPlan promotionPlan(PromotionScope scope) {
        var source=scope.source();
        var semester=scope.semester();
        String suggestedClass=promotedClassName(source.name(),source.grade().grade());
        var classes=semester==null ? List.<ClassLink>of() : db.query(CLASS_SQL+" WHERE c.semester_id=? AND g.grade=? ORDER BY c.name,c.id",
                RosterController::mapped,semester.id(),source.grade().grade()+1);
        Integer suggestedId=classes.stream().filter(room->room.name().equalsIgnoreCase(suggestedClass)).map(ClassLink::id).findFirst().orElse(null);
        String targetIssue=null;
        if (semester==null) targetIssue="Chưa có năm học "+scope.nextYear()+". Tạo năm học và lớp đích trước khi tiếp tục.";
        else if ("CLOSED".equals(semester.status()) || LocalDate.now().isAfter(semester.endDate())) targetIssue="Học kỳ I của năm học đích đã kết thúc.";
        else if (classes.isEmpty()) targetIssue="Chưa có lớp khối "+(source.grade().grade()+1)+" trong học kỳ I của năm học đích.";

        // Read eligibility from the confirmed decision, including decisions saved before this feature existed.
        var students=db.query("""
                SELECT st.id,st.name,st.status,st.deleted_at,target.id AS assigned_id,target.name AS assigned_name
                FROM year_assessment_decision review JOIN student st ON st.id=review.student_id
                LEFT JOIN class_term target ON target.id=(
                    SELECT d.class_term_id FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                    WHERE d.student_id=st.id AND c.semester_id=? AND d.valid_to IS NULL ORDER BY d.valid_from DESC,d.id DESC LIMIT 1)
                WHERE review.class_term_id=? AND JSON_UNQUOTE(JSON_EXTRACT(review.result,'$.result'))='PROMOTED'
                ORDER BY st.name,st.id
                """,(r,n)->new PromotionStudent(r.getInt("id"),StudentCode.display(r.getInt("id")),r.getString("name"),
                "ACTIVE".equals(r.getString("status")) && r.getObject("deleted_at")==null,
                r.getObject("assigned_id",Integer.class),r.getString("assigned_name")),semester==null ? null : semester.id(),source.id());
        return new PromotionPlan(scope.nextYear(),source.name(),suggestedClass,suggestedId,targetIssue,classes,students);
    }

    static String promotedClassName(String name,int grade) {
        String prefix=String.valueOf(grade);
        return grade>=10 && grade<12 && name.matches(prefix+"(?:\\D.*)?")
                ? (grade+1)+name.substring(prefix.length()) : null;
    }

    private Map<ClassLink,List<InputRow>> promotionGroups(PromotionPlan plan,PromotionRequest body) {
        if (plan.targetIssue()!=null) throw conflict(plan.targetIssue());
        if (body.rows()==null || body.rows().isEmpty() || body.rows().size()>MAX_IMPORT_ROWS) throw bad("Chọn danh sách học sinh cần xếp lớp.");
        var eligible=new HashSet<>(plan.students().stream().map(PromotionStudent::studentId).toList());
        var targets=new HashMap<Integer,ClassLink>();
        plan.classes().forEach(target->targets.put(target.id(),target));
        var groups=new LinkedHashMap<ClassLink,List<InputRow>>();
        for (int i=0;i<body.rows().size();i++) {
            var choice=body.rows().get(i);
            if (choice==null || !eligible.remove(choice.studentId()) || !targets.containsKey(choice.classId())) {
                throw bad("Có học sinh trùng, chưa đủ điều kiện hoặc lớp đích sai khối, năm học.");
            }
            groups.computeIfAbsent(targets.get(choice.classId()),key->new ArrayList<>()).add(new InputRow(i+1,choice.studentId(),null));
        }
        return groups;
    }

    private PromotionCheck checkPromotion(PromotionScope scope,Map<ClassLink,List<InputRow>> groups) {
        var issues=new ArrayList<PromotionIssue>();
        int additions=0;
        for (var entry:groups.entrySet()) {
            var checked=preview(entry.getKey(),scope.semester(),entry.getValue(),true,false);
            additions+=checked.studentIds().size();
            checked.rows().stream().filter(row->row.error()!=null)
                    .forEach(row->issues.add(new PromotionIssue(row.studentId(),row.error())));
        }
        return new PromotionCheck(issues,additions);
    }

    private void writeAllowed() {
        access.requireStaff("ROSTER_WRITE");
    }

    private ClassLink cloneTarget(CloneRequest body,ClassLink from) {
        ClassLink target=resolve(body.targetClassId(),body.targetTerm());
        if (from.term()!=1 || target.term()!=2 || from.grade().grade()!=target.grade().grade()
                || db.queryForObject("SELECT COUNT(DISTINCT school_year_id) FROM semester WHERE id IN (?,?)",
                        Integer.class,from.semesterId(),target.semesterId())!=1)
            throw bad("Chỉ sao chép từ HK1 sang HK2 cùng năm, cùng khối. Dùng xét lên lớp để xếp lớp năm sau.");
        return target;
    }

    private SchoolController.Semester editable(ClassLink link,boolean lock) {
        var semester=editableSemester(link.semesterId(),lock);
        // Recheck after taking the semester lock to coordinate with year/class configuration writes.
        if (lock) linked(link.id());
        return semester;
    }

    private SchoolController.Semester editableSemester(int semesterId,boolean lock) {
        var semester=SchoolController.findSemester(db,semesterId,lock);
        SchoolController.requireEditable(semester);
        if (LocalDate.now().isAfter(semester.endDate())) throw conflict("Học kỳ đã qua ngày kết thúc.");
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
            String studentCode=null;
            if (error==null) {
                var students=id==null||id<1?List.<StudentsController.Student>of():db.query(
                        "SELECT * FROM student WHERE id=? AND deleted_at IS NULL",StudentsController.STUDENT,id);
                if (students.isEmpty()) error="Không tìm thấy mã học sinh.";
                else {
                    var student=students.get(0);
                    name=student.name();
                    studentCode=student.studentCode();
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
                    } else if (occupied+additions.size()>=semester.maxClassSize()) error="Lớp "+target.name()+" đã đủ "+semester.maxClassSize()+"/"+semester.maxClassSize()+" học sinh.";
                    else additions.add(id);
                }
            }
            results.add(new PreviewRow(input.row(),id,studentCode,name,error));
        }
        return new Preview(results,additions,results.stream().allMatch(row->row.error()==null));
    }

    private void apply(ClassLink target,SchoolController.Semester semester,List<InputRow> rows,
                       boolean allowExisting,boolean override) {
        lockStudents(rows.stream().map(InputRow::studentId).filter(Objects::nonNull).filter(i->i>0).toList());
        Preview checked=preview(target,semester,rows,allowExisting,override);
        if (!checked.valid()) {
            var invalid=checked.rows().stream().filter(row->row.error()!=null).findFirst().orElseThrow();
            throw conflict("Dòng " + invalid.row() + ": " + invalid.error());
        }
        if (override) {
            List<Integer> removals=omittedIds(target,rows);
            requireRemovable(target.id(),removals);
            if (!removals.isEmpty()) db.batchUpdate("DELETE FROM class_detail WHERE class_term_id=? AND student_id=? AND valid_to IS NULL",
                    removals.stream().map(id->new Object[]{target.id(),id}).toList());
        }
        insertRoster(target,semester,checked.studentIds());
    }

    private void lockStudents(Collection<Integer> ids) {
        if (ids.isEmpty()) return;
        var sorted=ids.stream().distinct().sorted().toList();
        String placeholders=String.join(",",Collections.nCopies(sorted.size(),"?"));
        db.queryForList("SELECT id FROM student WHERE id IN ("+placeholders+") ORDER BY id FOR UPDATE",sorted.toArray());
    }

    private void insertRoster(ClassLink target,SchoolController.Semester semester,List<Integer> ids) {
        LocalDate today=LocalDate.now();
        LocalDateTime validFrom=(today.isBefore(semester.startDate())?semester.startDate():today).atStartOfDay();
        if (!ids.isEmpty()) db.batchUpdate("INSERT INTO class_detail(class_term_id,student_id,valid_from) VALUES (?,?,?)",
                ids.stream().map(id->new Object[]{target.id(),id,validFrom}).toList());
    }

    private List<Integer> omittedIds(ClassLink target,List<InputRow> sourceRows) {
        Set<Integer> preserve=new HashSet<>(sourceRows.stream().map(InputRow::studentId).toList());
        return activeIds(target.id()).stream().filter(id->!preserve.contains(id)).toList();
    }

    private Map<Integer,String> removalBlocks(int classId) {
        Map<Integer,String> reasons=new java.util.HashMap<>();
        db.query("""
                SELECT d.student_id, CASE
                  WHEN t.status='CLOSED' OR t.end_date<CURRENT_DATE THEN 'Học kỳ đã kết thúc'
                  WHEN EXISTS (SELECT 1 FROM score_entry e JOIN score_sheet s ON s.id=e.score_sheet_id
                         WHERE s.class_term_id=c.id AND e.student_id=d.student_id) THEN 'Đã có điểm'
                  WHEN EXISTS (SELECT 1 FROM score_change_request q JOIN score_sheet s ON s.id=q.score_sheet_id
                         WHERE s.class_term_id=c.id AND q.student_id=d.student_id) THEN 'Đã có đề nghị sửa điểm'
                  WHEN EXISTS (SELECT 1 FROM student_attendance a WHERE a.class_term_id=c.id AND a.student_id=d.student_id)
                    THEN 'Đã điểm danh'
                  WHEN EXISTS (SELECT 1 FROM student_conduct r WHERE r.semester_id=t.id AND r.student_id=d.student_id)
                    OR EXISTS (SELECT 1 FROM student_subject_assessment a JOIN semester_subject ss ON ss.id=a.semester_subject_id
                         WHERE ss.semester_id=t.id AND a.student_id=d.student_id)
                    OR EXISTS (SELECT 1 FROM year_assessment_decision y WHERE y.class_term_id=c.id AND y.student_id=d.student_id)
                    THEN 'Đã có đánh giá'
                END
                FROM class_detail d JOIN class_term c ON c.id=d.class_term_id JOIN semester t ON t.id=c.semester_id
                WHERE c.id=?
                """, rs -> {
            if (rs.getString(2)!=null) reasons.put(rs.getInt(1),rs.getString(2));
        },classId);
        return reasons;
    }

    private void requireRemovable(int classId,List<Integer> removals) {
        var blocked=removalBlocks(classId);
        for (int id:removals) {
            if (blocked.containsKey(id)) throw conflict("Không thể gỡ học sinh khỏi lớp. "+blocked.get(id)+".");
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
        var blocked=removalBlocks(link.id());
        var details=db.query("""
                SELECT s.*,d.id AS detail_id,d.valid_to FROM class_detail d JOIN student s ON s.id=d.student_id
                WHERE d.class_term_id=? AND s.deleted_at IS NULL ORDER BY s.name,s.id
                """,(r,n)->new Detail(r.getInt("detail_id"),StudentsController.STUDENT.mapRow(r,n),r.getTimestamp("valid_to")==null,
                blocked.get(r.getInt("id"))),link.id());
        return new Roster(link.id(),new SchoolController.ClassInfo(link.id(),link.grade(),link.name(),
                (int)details.stream().filter(Detail::isAvailable).count()),details,"_"+link.term());
    }

    private List<InputRow> parse(MultipartFile file) {
        return readWorkbook(file,false).stream().map(this::resolveWorkbookStudent).toList();
    }

    private InputRow resolveWorkbookStudent(WorkbookRow row) {
        if (row.code().isBlank() || row.code().length()>100) return new InputRow(row.row(),null,"Mã học sinh không hợp lệ.");
        try {
            Integer id=StudentCode.resolve(db,row.code());
            return new InputRow(row.row(),id,id==null?"Không tìm thấy mã học sinh.":null);
        } catch (ResponseStatusException error) {
            return new InputRow(row.row(),null,error.getReason());
        }
    }

    private List<WorkbookRow> readWorkbook(MultipartFile file,boolean multiClass) {
        if (file==null||file.isEmpty()||file.getSize()>2L*1024*1024) throw bad("Chọn tệp Excel khác rỗng, tối đa 2 MB.");
        String fileName=file.getOriginalFilename();
        if (fileName==null||!fileName.toLowerCase(Locale.ROOT).matches(".*\\.(xlsx|xls)$")) throw bad("Chỉ chấp nhận tệp .xlsx hoặc .xls.");
        try (var stream=file.getInputStream();var workbook=WorkbookFactory.create(stream)) {
            if (workbook.getNumberOfSheets()==0) throw bad("Tệp Excel không có bảng tính.");
            var sheet=workbook.getSheetAt(0);
            Row title=sheet.getRow(sheet.getFirstRowNum());
            var formatter=new DataFormatter(Locale.ROOT);
            int column=-1;
            int classColumn=-1;
            if (title!=null) {
                for (var cell:title) {
                    String key=Normalizer.normalize(formatter.formatCellValue(cell),Normalizer.Form.NFD)
                            .toLowerCase(Locale.ROOT).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]", "");
                    if (column<0 && Set.of("mshs","mahocsinh","mahocsinhnguon","studentid").contains(key)) column=cell.getColumnIndex();
                    if (classColumn<0 && Set.of("lop","tenlop").contains(key)) classColumn=cell.getColumnIndex();
                }
            }
            if (column<0) throw bad("Dòng tiêu đề cần cột Mã học sinh, MSHS hoặc student_id.");
            if (multiClass && classColumn<0) throw bad("Dòng tiêu đề cần cột Lớp.");
            var inputs=new ArrayList<WorkbookRow>();
            for (Row row:sheet) {
                if (row.getRowNum()==sheet.getFirstRowNum()) continue;
                boolean hasContent=false;
                for (var cell:row) if (!formatter.formatCellValue(cell).isBlank()) { hasContent=true;break; }
                if (!hasContent) continue;
                if (inputs.size()>=MAX_IMPORT_ROWS) throw bad("Tệp chỉ được có tối đa 500 dòng dữ liệu.");
                String className=multiClass?formatter.formatCellValue(row.getCell(classColumn)).strip():"";
                inputs.add(new WorkbookRow(row.getRowNum()+1,formatter.formatCellValue(row.getCell(column)).strip(),className));
            }
            if (inputs.isEmpty()) throw bad("Tệp Excel không có dòng học sinh.");
            return inputs;
        } catch (IOException | IllegalArgumentException | EncryptedDocumentException | POIXMLException failure) {
            throw bad("Không đọc được bảng tính. Vui lòng kiểm tra định dạng tệp Excel.");
        }
    }
}
