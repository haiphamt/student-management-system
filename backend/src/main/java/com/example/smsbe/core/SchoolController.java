package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/school-year")
public class SchoolController {
    record Year(int id,String year,boolean current) {}
    record SchoolCalendar(List<Year> years,List<Semester> semesters) {}
    record Grade(int id,int grade) {}
    record ClassInfo(int id,Grade grade,String name,int total) {}
    record GradeDetail(int id,int grade,List<ClassInfo> classes) {}
    record YearDetail(int id,String year,boolean current,List<GradeDetail> grades,List<Semester> semesters) {}
    record YearInput(String year,Boolean current,LocalDate semester1StartDate,LocalDate semester1EndDate,
                     LocalDate semester2StartDate,LocalDate semester2EndDate) {}
    record ClassInput(Integer grade,String name,Integer total) {}
    record Semester(int id,int schoolYearId,int term,LocalDate startDate,LocalDate endDate,String status,
                    int minAge,int maxAge,int maxClassSize,BigDecimal subjectPassScore,BigDecimal termPassScore,
                    int scoreScale,String subjectFormula,LocalDateTime gradeEntryDeadline) {}
    record SemesterInput(LocalDate startDate,LocalDate endDate,String status,Integer minAge,Integer maxAge,
                         Integer maxClassSize,BigDecimal subjectPassScore,BigDecimal termPassScore,Integer scoreScale,
                         String subjectFormula,LocalDateTime gradeEntryDeadline,Boolean clearGradeEntryDeadline) {}
    record SemesterSubject(int id,int semesterId,String subjectId,String name,BigDecimal weight,boolean qualitative) {}
    record SubjectInput(String subjectId,BigDecimal weight) {}

    private static final RowMapper<Year> YEAR=(r,n)->new Year(r.getInt("id"),r.getString("year"),r.getBoolean("is_current"));
    static final RowMapper<Semester> SEMESTER=(r,n)->new Semester(r.getInt("id"),r.getInt("school_year_id"),r.getInt("term")+1,
            r.getObject("start_date",LocalDate.class),r.getObject("end_date",LocalDate.class),r.getString("status"),r.getInt("min_age"),
            r.getInt("max_age"),r.getInt("max_class_size"),r.getBigDecimal("subject_pass_score"),r.getBigDecimal("term_pass_score"),
            r.getInt("score_scale"),"WEIGHTED_PER_SCORE",r.getObject("grade_entry_deadline",LocalDateTime.class));
    private static final RowMapper<SemesterSubject> SUBJECT=(r,n)->new SemesterSubject(r.getInt("id"),r.getInt("semester_id"),
            r.getString("subject_id"),r.getString("subject_name"),r.getBigDecimal("weight"),r.getBoolean("qualitative"));
    private static final String CLASS_LIST="""
            SELECT c.id,c.name,g.id AS grade_id,g.grade,
              (SELECT COUNT(*) FROM class_detail d WHERE d.class_term_id=c.id AND d.valid_to IS NULL) AS total
            FROM class_term c JOIN grade g ON g.id=c.grade_id JOIN semester s ON s.id=c.semester_id
            """;
    private static final RowMapper<ClassInfo> CLASS=(r,n)->new ClassInfo(r.getInt("id"),
            new Grade(r.getInt("grade_id"),r.getInt("grade")),r.getString("name"),r.getInt("total"));
    private final JdbcTemplate db;
    private final Access access;

    public SchoolController(JdbcTemplate db,Access access) {
        this.db=db;
        this.access=access;
    }

    @GetMapping
    ResponseWrapper<List<Year>> years() {
        access.require("SCHOOL_VIEW");
        return data(db.query("SELECT * FROM school_year ORDER BY year DESC",YEAR));
    }

    @GetMapping("/calendar")
    @Transactional(readOnly = true)
    ResponseWrapper<SchoolCalendar> calendar() {
        access.require("SCHOOL_VIEW");
        return data(new SchoolCalendar(
                db.query("SELECT * FROM school_year ORDER BY year DESC", YEAR),
                db.query("SELECT * FROM semester ORDER BY school_year_id,term", SEMESTER)));
    }

    @GetMapping("/{id}")
    ResponseWrapper<YearDetail> year(@PathVariable int id) {
        access.require("SCHOOL_VIEW");
        return data(detail(id));
    }

    @PostMapping
    @Transactional
    ResponseWrapper<Year> createYear(@RequestBody YearInput body) {
        access.requireStaff("SCHOOL_WRITE");
        String name=yearName(body.year());
        int first=Integer.parseInt(name.substring(0,4));
        LocalDate start1=given(body.semester1StartDate(),LocalDate.of(first,8,1));
        LocalDate end1=given(body.semester1EndDate(),LocalDate.of(first,12,31));
        LocalDate start2=given(body.semester2StartDate(),LocalDate.of(first+1,1,1));
        LocalDate end2=given(body.semester2EndDate(),LocalDate.of(first+1,5,31));
        if (!start1.isBefore(end1)||!end1.isBefore(start2)||!start2.isBefore(end2)) {
            throw bad("Ngày của hai học kỳ phải theo thứ tự và không chồng lấn.");
        }
        integers(db,"SELECT id FROM school_year ORDER BY id FOR UPDATE");
        noOverlap(null,start1,end1);
        noOverlap(null,start2,end2);
        boolean current=Boolean.TRUE.equals(body.current());
        if (current) db.update("UPDATE school_year SET is_current=FALSE WHERE is_current=TRUE");
        int id=insert(db,"INSERT INTO school_year(year,is_current) VALUES (?,?)",name,current);
        createSemester(id,0,start1,end1);
        createSemester(id,1,start2,end2);
        return data(new Year(id,name,current));
    }

    @PutMapping("/{id}")
    @Transactional
    ResponseWrapper<Year> renameYear(@PathVariable int id,@RequestBody YearInput body) {
        access.requireStaff("SCHOOL_WRITE");
        integers(db,"SELECT id FROM school_year ORDER BY id FOR UPDATE");
        Year old=findYear(id);
        String name=yearName(body.year());
        var terms = db.query("SELECT * FROM semester WHERE school_year_id=? ORDER BY term FOR UPDATE",SEMESTER,id);
        if (terms.size()!=2) throw conflict("Năm học cần có đủ hai học kỳ.");
        Semester first=terms.get(0), second=terms.get(1);
        var start1=given(body.semester1StartDate(),first.startDate());
        var end1=given(body.semester1EndDate(),first.endDate());
        var start2=given(body.semester2StartDate(),second.startDate());
        var end2=given(body.semester2EndDate(),second.endDate());
        if (!start1.isBefore(end1) || !end1.isBefore(start2) || !start2.isBefore(end2))
            throw bad("Học kỳ 1 phải kết thúc trước khi học kỳ 2 bắt đầu. Kiểm tra thứ tự các ngày.");
        if (!name.equals(old.year()) || !start1.equals(first.startDate()) || !end2.equals(second.endDate())) {
            if (start1.getYear()!=Integer.parseInt(name.substring(0,4)) || end2.getYear()!=Integer.parseInt(name.substring(5)))
                throw bad("Lịch hai học kỳ phải khớp với tên năm học.");
        }
        adjustDates(first,start1,end1);
        adjustDates(second,start2,end2);
        boolean current=given(body.current(),old.current());
        if (current) db.update("UPDATE school_year SET is_current=FALSE WHERE is_current=TRUE");
        db.update("UPDATE school_year SET year=?,is_current=? WHERE id=?",name,current,id);
        return data(new Year(id,name,current));
    }

    private void adjustDates(Semester term, LocalDate start, LocalDate end) {
        if (start.equals(term.startDate()) && end.equals(term.endDate())) return;
        if ("CLOSED".equals(term.status())) throw conflict("Không thể đổi lịch học kỳ đã kết thúc.");
        if (term.gradeEntryDeadline()!=null && term.gradeEntryDeadline().toLocalDate().isBefore(start))
            throw bad("Hạn nhập điểm đang trước ngày bắt đầu học kỳ.");
        if (db.queryForObject("""
                SELECT COUNT(*) FROM semester WHERE school_year_id<>? AND start_date<=? AND end_date>=?
                """,Integer.class,term.schoolYearId(),end,start)>0) throw conflict("Lịch trùng với năm học khác.");
        if (db.queryForObject("""
                SELECT (SELECT COUNT(*) FROM student WHERE admitted_on BETWEEN ? AND ? AND admitted_on NOT BETWEEN ? AND ?)
                     + (SELECT COUNT(*) FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                        WHERE c.semester_id=? AND DATE(d.valid_from) NOT BETWEEN ? AND ?)
                     + (SELECT COUNT(*) FROM score_sheet ss JOIN class_term c ON c.id=ss.class_term_id
                        WHERE c.semester_id=? AND ss.assessed_on NOT BETWEEN ? AND ?)
                     + (SELECT COUNT(*) FROM student_attendance a JOIN class_term c ON c.id=a.class_term_id
                        WHERE c.semester_id=? AND a.attendance_date NOT BETWEEN ? AND ?)
                """,Integer.class,term.startDate(),term.endDate(),start,end,term.id(),start,end,term.id(),start,end,
                term.id(),start,end)>0)
            throw conflict("Lịch mới loại bỏ ngày tiếp nhận, xếp lớp hoặc kiểm tra đã ghi nhận.");
        db.update("UPDATE semester SET start_date=?,end_date=? WHERE id=?",start,end,term.id());
    }

    @GetMapping("/{id}/semesters")
    ResponseWrapper<List<Semester>> semesters(@PathVariable int id) {
        access.require("SCHOOL_VIEW");
        findYear(id);
        return data(listSemesters(id));
    }

    @PutMapping("/semesters/{semesterId}")
    @Transactional
    ResponseWrapper<Semester> editSemester(@PathVariable int semesterId,@RequestBody SemesterInput body) {
        access.requireStaff("SCHOOL_WRITE");
        integers(db,"SELECT id FROM school_year ORDER BY id FOR UPDATE");
        Semester old=findSemester(db,semesterId,true);
        if (old.status().equals("CLOSED")) throw conflict("Học kỳ đã đóng, không thể sửa quy định hoặc lịch học.");
        LocalDate start=given(body.startDate(),old.startDate());
        LocalDate end=given(body.endDate(),old.endDate());
        if (!start.isBefore(end)) throw bad("Ngày bắt đầu phải trước ngày kết thúc.");
        if (!start.equals(old.startDate())||!end.equals(old.endDate())) {
            noOverlap(semesterId,start,end);
            for (Semester other:listSemesters(old.schoolYearId())) {
                if ((other.term()<old.term()&&!other.endDate().isBefore(start)) ||
                        (other.term()>old.term()&&!end.isBefore(other.startDate()))) {
                    throw bad("Học kỳ 1 phải kết thúc trước khi học kỳ 2 bắt đầu.");
                }
            }
            Integer used=db.queryForObject("""
                    SELECT (SELECT COUNT(*) FROM class_detail d JOIN class_term c ON c.id=d.class_term_id WHERE c.semester_id=?)
                         + (SELECT COUNT(*) FROM student WHERE admitted_on BETWEEN ? AND ?) AS used_rows
                    """,Integer.class,semesterId,old.startDate(),old.endDate());
            if (used!=null&&used>0) throw conflict("Học kỳ đã có dữ liệu theo lịch hiện tại.");
        }
        String status=given(body.status(),old.status());
        int minAge=given(body.minAge(),old.minAge());
        int maxAge=given(body.maxAge(),old.maxAge());
        int maxSize=given(body.maxClassSize(),old.maxClassSize());
        int scale=given(body.scoreScale(),old.scoreScale());
        var subject=given(body.subjectPassScore(),old.subjectPassScore());
        var term=given(body.termPassScore(),old.termPassScore());
        if (body.subjectFormula()!=null && !"WEIGHTED_PER_SCORE".equals(body.subjectFormula())) {
            throw bad("Điểm môn áp hệ số cho từng điểm.");
        }
        if (!Set.of("PLANNED","OPEN","CLOSED").contains(status) || (old.status().equals("OPEN")&&status.equals("PLANNED"))
                || minAge<0||maxAge<minAge||maxAge>120||maxSize<1||scale<0||scale>2
                || !validScore(subject)||!validScore(term)) {
            throw bad("Trạng thái hoặc quy định của học kỳ không hợp lệ.");
        }
        boolean clearDeadline=Boolean.TRUE.equals(body.clearGradeEntryDeadline());
        if (clearDeadline && body.gradeEntryDeadline()!=null) throw bad("Chọn đặt hạn hoặc bỏ hạn nhập điểm.");
        LocalDateTime cutoff=clearDeadline?null:given(body.gradeEntryDeadline(),old.gradeEntryDeadline());
        if (cutoff!=null && cutoff.toLocalDate().isBefore(start)) {
            throw bad("Hạn nhập điểm không thể trước ngày bắt đầu học kỳ.");
        }
        if (old.gradeEntryDeadline()!=null && !Objects.equals(old.gradeEntryDeadline(),cutoff)
                && !LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).isBefore(old.gradeEntryDeadline())) {
            throw conflict("Hạn nhập điểm đã qua. Điều chỉnh điểm bằng quy trình xét duyệt.");
        }
        if (maxSize!=old.maxClassSize()) {
            var conflicts=db.query("""
                    SELECT c.name,COUNT(*) AS total FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                    WHERE c.semester_id=? AND d.valid_to IS NULL GROUP BY c.id,c.name HAVING COUNT(*)>?
                    ORDER BY total DESC,c.name LIMIT 1
                    """,(r,n)->"Lớp "+r.getString("name")+" có "+r.getInt("total")
                    +" học sinh, vượt giới hạn mới là "+maxSize+".",semesterId,maxSize);
            if (!conflicts.isEmpty()) throw conflict(conflicts.get(0));
        }
        db.update("""
                UPDATE semester SET start_date=?,end_date=?,status=?,min_age=?,max_age=?,max_class_size=?,
                    subject_pass_score=?,term_pass_score=?,score_scale=?,subject_formula='WEIGHTED_PER_SCORE',
                    grade_entry_deadline=? WHERE id=?
                """,start,end,status,minAge,maxAge,maxSize,subject,term,scale,cutoff,semesterId);
        return data(findSemester(db,semesterId,false));
    }

    @GetMapping("/semesters/{semesterId}/classes")
    ResponseWrapper<List<ClassInfo>> semesterClasses(@PathVariable int semesterId) {
        var actor=access.require("SCHOOL_VIEW");
        findSemester(db,semesterId,false);
        return data(Access.TEACHER.equals(actor.role()) ? db.query(CLASS_LIST+"""
                WHERE s.id=? AND EXISTS(SELECT 1 FROM teaching_assignment a WHERE a.class_term_id=c.id
                     AND a.teacher_user_id=? AND a.is_active=TRUE) ORDER BY g.grade,c.name
                """,CLASS,semesterId,actor.id()) : db.query(CLASS_LIST+" WHERE s.id=? ORDER BY g.grade,c.name",CLASS,semesterId));
    }

    @PostMapping("/{id}/class")
    @Transactional
    ResponseWrapper<YearDetail> addClass(@PathVariable int id,@RequestBody ClassInput body) {
        access.requireStaff("SCHOOL_WRITE");
        findYear(id);
        String name=required(body.name(),255,"Tên lớp");
        int grade=one(db,"SELECT id FROM grade WHERE grade=?",(r,n)->r.getInt(1),"khối lớp",body.grade());
        List<Semester> terms=listSemesters(id);
        for (Semester term:terms) {
            Semester locked=findSemester(db,term.id(),true);
            if (!locked.status().equals("CLOSED")) {
                checkClassName(locked.id(),name,null);
                db.update("INSERT INTO class_term(semester_id,grade_id,name) VALUES (?,?,?)",locked.id(),grade,name);
            }
        }
        if (terms.stream().allMatch(s->s.status().equals("CLOSED"))) throw conflict("Năm học không có học kỳ có thể mở lớp.");
        return data(detail(id));
    }

    @PutMapping("/{id}/class/{classId}")
    @Transactional
    ResponseWrapper<YearDetail> renameClass(@PathVariable int id,@PathVariable int classId,@RequestBody ClassInput body) {
        access.requireStaff("SCHOOL_WRITE");
        ClassInfo alias=findClass(id,classId);
        String name=required(body.name(),255,"Tên lớp");
        for (Semester term:listSemesters(id)) {
            Semester locked=findSemester(db,term.id(),true);
            if (!locked.status().equals("CLOSED")) checkClassName(locked.id(),name,alias.name());
        }
        int affected=db.update("""
                UPDATE class_term c JOIN semester s ON s.id=c.semester_id SET c.name=?
                WHERE s.school_year_id=? AND c.grade_id=? AND c.name=? AND s.status<>'CLOSED'
                """,name,id,alias.grade().id(),alias.name());
        if (affected==0 && !name.equals(alias.name())) throw conflict("Lớp thuộc học kỳ đã đóng.");
        return data(detail(id));
    }

    private void checkClassName(int semesterId,String name,String previous) {
        if (!integers(db,"SELECT id FROM class_term WHERE semester_id=? AND name=? AND (? IS NULL OR name<>?) FOR UPDATE",
                semesterId,name,previous,previous).isEmpty()) {
            throw conflict("Tên lớp "+name+" đã tồn tại trong học kỳ này.");
        }
    }

    @DeleteMapping("/{id}/class/{classId}")
    @Transactional
    ResponseWrapper<YearDetail> removeClass(@PathVariable int id,@PathVariable int classId) {
        access.requireStaff("SCHOOL_WRITE");
        ClassInfo alias=findClass(id,classId);
        int affected=db.update("""
                DELETE c FROM class_term c JOIN semester s ON s.id=c.semester_id
                WHERE s.school_year_id=? AND c.grade_id=? AND c.name=? AND s.status<>'CLOSED'
                """,id,alias.grade().id(),alias.name());
        if (affected==0) throw conflict("Lớp thuộc học kỳ đã đóng.");
        return data(detail(id));
    }

    @GetMapping("/semesters/{semesterId}/subjects")
    ResponseWrapper<List<SemesterSubject>> semesterSubjects(@PathVariable int semesterId) {
        access.require("SCHOOL_VIEW");
        findSemester(db,semesterId,false);
        return data(db.query("SELECT * FROM semester_subject WHERE semester_id=? AND is_active=TRUE ORDER BY subject_name,id",SUBJECT,semesterId));
    }

    @PostMapping("/semesters/{semesterId}/subjects")
    @Transactional
    ResponseWrapper<SemesterSubject> addSubject(@PathVariable int semesterId,@RequestBody SubjectInput body) {
        access.requireStaff("SCHOOL_WRITE");
        requireEditable(findSemester(db,semesterId,true));
        String code=required(body.subjectId(),255,"Mã môn");
        var catalogSubject=one(db,"SELECT name,weight,qualitative FROM subject WHERE id=? AND is_active=TRUE",
                (r,n)->new SemesterSubject(0,semesterId,code,r.getString("name"),r.getBigDecimal("weight"),r.getBoolean("qualitative")),"môn học đang sử dụng",code);
        if (!integers(db,"SELECT id FROM semester_subject WHERE semester_id=? AND (subject_id=? OR subject_name=?) FOR UPDATE",
                semesterId,code,catalogSubject.name()).isEmpty()) throw conflict("Mã hoặc tên môn đã có trong học kỳ này.");
        int id=insert(db,"INSERT INTO semester_subject(semester_id,subject_id,subject_name,weight,qualitative) VALUES(?,?,?,?,?)",
                semesterId,code,catalogSubject.name(),body.weight()==null?catalogSubject.weight():weight(body.weight()),catalogSubject.qualitative());
        return data(one(db,"SELECT * FROM semester_subject WHERE id=?",SUBJECT,"môn học theo học kỳ",id));
    }

    @DeleteMapping("/semesters/{semesterId}/subjects/{assignmentId}")
    @Transactional
    ResponseWrapper<Void> removeSubject(@PathVariable int semesterId,@PathVariable int assignmentId) {
        access.requireStaff("SCHOOL_WRITE");
        requireEditable(findSemester(db,semesterId,true));
        one(db,"SELECT * FROM semester_subject WHERE id=? AND semester_id=?",SUBJECT,"môn học theo học kỳ",assignmentId,semesterId);
        try {
            db.update("DELETE FROM semester_subject WHERE id=? AND semester_id=?",assignmentId,semesterId);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw conflict("Môn học đã được phân công hoặc có bảng điểm trong học kỳ này.");
        }
        return data(null);
    }

    private YearDetail detail(int id) {
        Year year=findYear(id);
        List<GradeDetail> grades=new ArrayList<>();
        for (Grade g:db.query("SELECT id,grade FROM grade ORDER BY grade",(r,n)->new Grade(r.getInt(1),r.getInt(2)))) {
            List<ClassInfo> classes=db.query(CLASS_LIST+"""
                    WHERE s.school_year_id=? AND g.id=? AND c.id=(
                      SELECT MIN(c2.id) FROM class_term c2 JOIN semester s2 ON s2.id=c2.semester_id
                      WHERE s2.school_year_id=s.school_year_id AND c2.grade_id=c.grade_id AND c2.name=c.name)
                    ORDER BY c.name
                    """,CLASS,id,g.id());
            if (Access.TEACHER.equals(access.current().role())) {
                var names=db.queryForList("""
                        SELECT DISTINCT c.name FROM class_term c JOIN semester s ON s.id=c.semester_id JOIN teaching_assignment a ON a.class_term_id=c.id
                        WHERE s.school_year_id=? AND c.grade_id=? AND a.teacher_user_id=? AND a.is_active=TRUE
                        """,String.class,id,g.id(),access.current().id());
                classes=classes.stream().filter(c->names.contains(c.name())).toList();
            }
            grades.add(new GradeDetail(g.id(),g.grade(),classes));
        }
        return new YearDetail(year.id(),year.year(),year.current(),grades,listSemesters(id));
    }

    private Year findYear(int id) { return one(db,"SELECT * FROM school_year WHERE id=?",YEAR,"năm học",id); }

    private List<Semester> listSemesters(int id) {
        return db.query("SELECT * FROM semester WHERE school_year_id=? ORDER BY term",SEMESTER,id);
    }

    private ClassInfo findClass(int yearId,int id) {
        return one(db,CLASS_LIST+" WHERE s.school_year_id=? AND c.id=?",CLASS,"lớp",yearId,id);
    }

    private static String yearName(String raw) {
        String name=required(raw,20,"Năm học").replace('–','-').replace('—','-');
        if (!name.matches("20[0-9]{2}-20[0-9]{2}") || Integer.parseInt(name.substring(5))!=Integer.parseInt(name.substring(0,4))+1) {
            throw bad("Năm học phải có dạng 2026-2027 và hai năm liên tiếp.");
        }
        return name;
    }

    private void noOverlap(Integer id,LocalDate start,LocalDate end) {
        Integer count=db.queryForObject("SELECT COUNT(*) FROM semester WHERE (? IS NULL OR id<>?) AND start_date<=? AND end_date>=?",
                Integer.class,id,id,end,start);
        if (count!=null&&count>0) throw conflict("Lịch học kỳ chồng lấn với học kỳ đã tồn tại.");
    }

    private void createSemester(int id,int term,LocalDate start,LocalDate end) {
        LocalDate today=LocalDate.now();
        String status=today.isBefore(start)?"PLANNED":today.isAfter(end)?"CLOSED":"OPEN";
        db.update("""
                INSERT INTO semester(school_year_id,term,start_date,end_date,status,min_age,max_age,max_class_size,
                    subject_pass_score,term_pass_score,score_scale,subject_formula) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                """,id,term,start,end,status,cfg("minAge","15"),cfg("maxAge","20"),cfg("maxTotal","40"),
                cfg("minScorePass","5"),cfg("termPassScore","5"),cfg("scoreScale","1"),"WEIGHTED_PER_SCORE");
        db.update("""
                INSERT INTO semester_subject(semester_id,subject_id,subject_name,weight,qualitative)
                SELECT id0.id,s.id,s.name,s.weight,s.qualitative FROM subject s CROSS JOIN
                  (SELECT id FROM semester WHERE school_year_id=? AND term=?) id0 WHERE s.is_active=TRUE
                """,id,term);
    }

    private String cfg(String code,String fallback) {
        return db.queryForList("SELECT value FROM global_config WHERE config_key=?",String.class,code).stream().findFirst().orElse(fallback);
    }

    static Semester findSemester(JdbcTemplate db,int id,boolean lock) {
        return one(db,"SELECT * FROM semester WHERE id=?"+(lock?" FOR UPDATE":""),SEMESTER,"học kỳ",id);
    }

    static void requireEditable(Semester semester) {
        if (semester.status().equals("CLOSED")) throw conflict("Học kỳ đã đóng.");
    }

    public static boolean validScore(BigDecimal score) {
        return score!=null&&score.compareTo(BigDecimal.ZERO)>=0&&score.compareTo(BigDecimal.TEN)<=0&&score.stripTrailingZeros().scale()<=2;
    }

    private static <T> T given(T value,T fallback) { return value==null?fallback:value; }
}
