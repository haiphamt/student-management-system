package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.Access.Actor;
import com.example.smsbe.core.StudentCode;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;

@RestController
@RequestMapping("/v1/homeroom")
public class HomeroomController {
    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Set<String> LEVELS = Set.of("GOOD", "FAIR", "PASS", "FAIL");
    private static final Set<String> ATTENDANCE = Set.of("PRESENT", "EXCUSED", "UNEXCUSED");
    static final Set<String> OUTCOMES = Set.of("PASS", "FAIL", "EXEMPT");

    record Classroom(int id, int yearId, String year, int term, String name, Integer teacherId, String teacherName,
                     LocalDate startDate, LocalDate endDate, boolean homeroom) {}
    record Teacher(int id, String name) {}
    record Subject(int id, String name, boolean writable) {}
    record GradeSubject(int id, String name, boolean qualitative) {}
    record GradeMark(String label, BigDecimal score, boolean finalized) {}
    record SubjectGrade(int subjectId, BigDecimal average, String outcome, List<GradeMark> marks) {}
    record GradePupil(int id, String code, String name, List<SubjectGrade> grades, AcademicReports.Standing standing) {}
    record ClassGrades(List<GradeSubject> subjects, List<GradePupil> pupils) {}
    record Catalog(List<Classroom> classes, List<Teacher> teachers, Set<Integer> qualitativeClassIds) {}
    record Assignment(Integer teacherId) {}
    record Pupil(int id, String code, String name, String value, String comment) {}
    record Entry(int studentId, String value, String comment) {}
    record Entries(List<Entry> rows) {}
    record Room(int id, int semesterId, int yearId, LocalDate start, LocalDate end, Integer teacher, String semesterStatus) {}

    private final JdbcTemplate db;
    private final Access access;
    private final AcademicWorkflow workflow;

    HomeroomController(JdbcTemplate db, Access access, AcademicWorkflow workflow) {
        this.db = db;
        this.access = access;
        this.workflow = workflow;
    }

    @GetMapping
    ResponseWrapper<Catalog> catalog() {
        var actor = access.require("HOMEROOM_VIEW");
        boolean teacher = Access.TEACHER.equals(actor.role());
        var rooms = db.query("""
                SELECT c.id,s.school_year_id,y.year,s.term,c.name,c.homeroom_teacher_id,u.display_name,s.start_date,s.end_date
                FROM class_term c JOIN semester s ON c.semester_id=s.id JOIN school_year y ON s.school_year_id=y.id
                LEFT JOIN app_user u ON c.homeroom_teacher_id=u.id
                WHERE (?=FALSE OR c.homeroom_teacher_id=? OR EXISTS (
                    SELECT 1 FROM teaching_assignment a WHERE a.class_term_id=c.id AND a.teacher_user_id=? AND a.is_active=TRUE))
                ORDER BY y.year DESC,s.term DESC,c.name,c.id
                """, (rs, n) -> new Classroom(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getInt(4)+1,
                rs.getString(5), rs.getObject(6, Integer.class), rs.getString(7), rs.getObject(8, LocalDate.class),
                rs.getObject(9, LocalDate.class), !teacher || Integer.valueOf(actor.id()).equals(rs.getObject(6, Integer.class))),
                teacher, actor.id(), actor.id());
        var teachers = actor.permissions().contains("TEACHING_WRITE") ? db.query("""
                SELECT u.id,CASE WHEN COUNT(*) OVER (PARTITION BY u.display_name)>1
                    THEN CONCAT(u.display_name,' · ',u.username) ELSE u.display_name END
                FROM app_user u JOIN app_role r ON r.id=u.role_id
                WHERE r.code='TEACHER' AND u.is_active=TRUE ORDER BY u.display_name,u.id
                """, (rs, n) -> new Teacher(rs.getInt(1), rs.getString(2))) : List.<Teacher>of();
        var qualitativeClasses = new HashSet<Integer>();
        if (teacher) db.query("""
                SELECT DISTINCT a.class_term_id FROM teaching_assignment a
                JOIN semester_subject s ON s.id=a.semester_subject_id
                JOIN class_term c ON c.id=a.class_term_id AND c.semester_id=s.semester_id
                WHERE a.teacher_user_id=? AND a.is_active=TRUE AND s.is_active=TRUE AND s.qualitative=TRUE
                """, rs -> {
            qualitativeClasses.add(rs.getInt(1));
        }, actor.id());
        return ok(new Catalog(rooms, teachers, qualitativeClasses));
    }

    @PutMapping("/{classId}/teacher")
    @Transactional
    ResponseWrapper<Boolean> assign(@PathVariable int classId, @RequestBody Assignment body) {
        access.requireStaff("TEACHING_WRITE");
        room(classId, true);
        if (body.teacherId() != null && db.queryForObject("""
                SELECT COUNT(*) FROM app_user u JOIN app_role r ON r.id=u.role_id
                WHERE u.id=? AND u.is_active=TRUE AND r.code='TEACHER'
                """, Integer.class, body.teacherId()) != 1) throw bad("Chọn tài khoản giáo viên đang hoạt động.");
        db.update("UPDATE class_term SET homeroom_teacher_id=? WHERE id=?", body.teacherId(), classId);
        return ok(true);
    }

    @GetMapping("/{classId}/subjects")
    ResponseWrapper<List<Subject>> subjects(@PathVariable int classId, @RequestParam(defaultValue="false") boolean assignedOnly) {
        var actor = access.require("HOMEROOM_VIEW");
        var room = room(classId, false);
        boolean teacher = Access.TEACHER.equals(actor.role());
        boolean seeClass = !teacher || (!assignedOnly && Integer.valueOf(actor.id()).equals(room.teacher()));
        boolean gradeWrite = teacher && actor.permissions().contains("GRADE_WRITE");
        return ok(db.query("""
                SELECT ss.id,ss.subject_name,EXISTS (SELECT 1 FROM teaching_assignment a WHERE a.class_term_id=?
                    AND a.semester_subject_id=ss.id AND a.teacher_user_id=? AND a.is_active=TRUE) assigned
                FROM semester_subject ss WHERE ss.semester_id=? AND ss.is_active=TRUE AND ss.qualitative=TRUE
                ORDER BY ss.subject_name
                """, (rs, n) -> new Subject(rs.getInt(1), rs.getString(2), rs.getBoolean(3)),
                classId, actor.id(), room.semesterId()).stream()
                .filter(subject -> seeClass || subject.writable())
                .map(subject -> new Subject(subject.id(), subject.name(), subject.writable() && gradeWrite)).toList());
    }

    @GetMapping("/{classId}/attendance")
    ResponseWrapper<List<Pupil>> attendance(@PathVariable int classId, @RequestParam LocalDate date) {
        var room = room(classId, false);
        homeroomActor(room, false);
        return ok(attendanceRows(room, date));
    }

    @GetMapping("/{classId}/grades")
    @Transactional(readOnly = true)
    ResponseWrapper<ClassGrades> grades(@PathVariable int classId) {
        var actor = access.require("HOMEROOM_VIEW");
        var room = room(classId, false);
        if (!Access.TEACHER.equals(actor.role()) || !Integer.valueOf(actor.id()).equals(room.teacher())) {
            throw Access.forbidden();
        }
        var semester = workflow.semester(room.semesterId(), false);
        var subjects = db.query("""
                SELECT id,subject_name,qualitative FROM semester_subject WHERE semester_id=? AND is_active=TRUE
                ORDER BY subject_name,id
                """, (rs, n) -> new GradeSubject(rs.getInt(1), rs.getString(2),
                rs.getBoolean(3)), room.semesterId());
        if ("PLANNED".equals(semester.status())) return ok(new ClassGrades(subjects, List.of()));

        var at = AcademicReports.asOf(semester, LocalDateTime.now(SCHOOL_ZONE));
        var roster = AcademicReports.classMarks(db, room.semesterId(), classId, at);
        var outcomes = new HashMap<Integer, Map<Integer, String>>();
        db.query("""
                SELECT DISTINCT a.student_id,a.semester_subject_id,a.outcome
                FROM student_subject_assessment a
                JOIN semester_subject s ON s.id=a.semester_subject_id
                JOIN class_detail d ON d.student_id=a.student_id
                WHERE s.semester_id=? AND s.is_active=TRUE
                  AND d.class_term_id=? AND d.valid_from<=? AND (d.valid_to IS NULL OR d.valid_to>?)
                """, rs -> {
            outcomes.computeIfAbsent(rs.getInt(1), ignored -> new HashMap<>())
                    .put(rs.getInt(2), rs.getString(3));
        }, room.semesterId(), classId, at, at);
        boolean entryClosed = AcademicWorkflow.entryClosed(semester);
        var standings = AcademicReports.standings(db,semester,entryClosed ? roster :
                AcademicReports.classMarks(db,room.semesterId(),classId,at,true));
        var pupils = roster.names().entrySet().stream().map(pupil -> {
            int id = pupil.getKey();
            var ratings = outcomes.getOrDefault(id, Map.of());
            var marks = roster.marks().getOrDefault(id, Map.of());
            var grades = subjects.stream().map(subject -> {
                String outcome = ratings.get(subject.id());
                if (subject.qualitative() || "EXEMPT".equals(outcome)) {
                    return new SubjectGrade(subject.id(), null, outcome, List.of());
                }
                var columns = marks.getOrDefault(subject.id(), List.of());
                var result = AcademicReports.studentScore(List.of(new AcademicReports.Subject(subject.id(), BigDecimal.ONE)),
                        marks, semester.scale(), true, entryClosed);
                return new SubjectGrade(subject.id(), result.missing() ? null : result.score(), null,
                        columns.stream().map(mark -> new GradeMark(mark.label(), mark.score(),
                                !mark.uncreated() && (mark.locked() || entryClosed))).toList());
            }).toList();
            return new GradePupil(id, StudentCode.display(id), pupil.getValue(), grades, standings.get(id));
        }).toList();
        return ok(new ClassGrades(subjects, pupils));
    }

    @PutMapping("/{classId}/attendance")
    @Transactional
    ResponseWrapper<Boolean> saveAttendance(@PathVariable int classId, @RequestParam LocalDate date, @RequestBody Entries body) {
        var room = room(classId, true);
        var actor = homeroomActor(room, true);
        ensureEditable(room);
        var roster = attendanceRows(room, date);
        var rows = validate(body, roster, ATTENDANCE);
        if (rows.size() != roster.size()) throw bad("Chọn trạng thái cho toàn bộ danh sách của buổi học.");
        ensureUnconfirmed(room, rows);
        db.batchUpdate("""
                INSERT INTO student_attendance(class_term_id,attendance_date,student_id,status,recorded_by)
                VALUES (?,?,?,?,?) AS entry ON DUPLICATE KEY UPDATE status=entry.status, recorded_by=entry.recorded_by
                """, rows.stream().map(row -> new Object[]{classId,date,row.studentId(),row.value(),actor.id()}).toList());
        return ok(true);
    }

    @GetMapping("/{classId}/conduct")
    ResponseWrapper<List<Pupil>> conduct(@PathVariable int classId) {
        var room = room(classId, false);
        homeroomActor(room, false);
        return ok(conductRows(room));
    }

    @PutMapping("/{classId}/conduct")
    @Transactional
    ResponseWrapper<Boolean> saveConduct(@PathVariable int classId, @RequestBody Entries body) {
        var room = room(classId, true);
        var actor = homeroomActor(room, true);
        ensureEditable(room);
        var rows = validate(body, conductRows(room), LEVELS);
        ensureUnconfirmed(room, rows);
        db.batchUpdate("""
                INSERT INTO student_conduct(semester_id,student_id,level,comment,recorded_by)
                VALUES (?,?,?,?,?) AS entry ON DUPLICATE KEY UPDATE level=entry.level, comment=entry.comment, recorded_by=entry.recorded_by
                """, rows.stream().map(row -> new Object[]{room.semesterId(),row.studentId(),row.value(),row.comment(),actor.id()}).toList());
        return ok(true);
    }

    @GetMapping("/{classId}/subjects/{subjectId}")
    ResponseWrapper<List<Pupil>> outcomes(@PathVariable int classId, @PathVariable int subjectId) {
        var room = room(classId, false);
        subjectActor(room, subjectId, false);
        return ok(subjectRows(room, subjectId));
    }

    @PutMapping("/{classId}/subjects/{subjectId}")
    @Transactional
    ResponseWrapper<Boolean> saveOutcomes(@PathVariable int classId, @PathVariable int subjectId, @RequestBody Entries body) {
        var room = room(classId, true);
        var actor = subjectActor(room, subjectId, true);
        ensureEditable(room);
        var rows = validate(body, subjectRows(room, subjectId), OUTCOMES);
        ensureUnconfirmed(room, rows);
        db.batchUpdate("""
                INSERT INTO student_subject_assessment(semester_subject_id,student_id,outcome,recorded_by)
                VALUES (?,?,?,?) AS entry ON DUPLICATE KEY UPDATE outcome=entry.outcome, recorded_by=entry.recorded_by
                """, rows.stream().map(row -> new Object[]{subjectId,row.studentId(),row.value(),actor.id()}).toList());
        return ok(true);
    }

    private Actor homeroomActor(Room room, boolean write) {
        var actor = access.require("HOMEROOM_VIEW");
        if (Access.TEACHER.equals(actor.role())) {
            if (!Integer.valueOf(actor.id()).equals(room.teacher())) throw Access.forbidden();
        } else if (write) throw Access.forbidden();
        return actor;
    }

    private Actor subjectActor(Room room, int subjectId, boolean write) {
        var actor = access.require("HOMEROOM_VIEW");
        if (write || !Integer.valueOf(actor.id()).equals(room.teacher())) {
            access.requireTeaching(actor, room.id(), subjectId);
        }
        if (write && !(Access.TEACHER.equals(actor.role()) && actor.permissions().contains("GRADE_WRITE"))) throw Access.forbidden();
        boolean qualitative = db.queryForList("SELECT qualitative FROM semester_subject WHERE id=? AND semester_id=? AND is_active=TRUE", Boolean.class,
                subjectId, room.semesterId()).stream().findFirst().orElse(false);
        if (!qualitative) throw bad("Chọn môn được đánh giá bằng nhận xét trong học kỳ của lớp.");
        return actor;
    }

    Room room(int classId, boolean lock) {
        var room = workflow.one("""
                SELECT c.id,c.semester_id,s.school_year_id,s.start_date,s.end_date,c.homeroom_teacher_id,s.status
                FROM class_term c JOIN semester s ON s.id=c.semester_id WHERE c.id=?
                """ + (lock ? " FOR UPDATE" : ""), (rs,n) -> new Room(rs.getInt(1),rs.getInt(2),rs.getInt(3),
                rs.getObject(4,LocalDate.class),rs.getObject(5,LocalDate.class),rs.getObject(6,Integer.class),rs.getString(7)), classId);
        if (lock) db.queryForObject("SELECT id FROM school_year WHERE id=? FOR UPDATE", Integer.class, room.yearId());
        return room;
    }

    private static void ensureEditable(Room room) {
        if ("PLANNED".equals(room.semesterStatus())) throw bad("Học kỳ chưa mở.");
    }

    private void ensureUnconfirmed(Room room, List<Entry> entries) {
        var confirmed = new HashSet<>(db.queryForList("""
                SELECT d.student_id FROM year_assessment_decision d JOIN class_term c ON c.id=d.class_term_id
                JOIN semester s ON s.id=c.semester_id WHERE s.school_year_id=?
                """, Integer.class,room.yearId()));
        if (entries.stream().anyMatch(row -> confirmed.contains(row.studentId()))) {
            throw bad("Kết quả cuối năm đã được xác nhận. Hồ sơ của học sinh này đã khóa.");
        }
    }

    private List<Pupil> attendanceRows(Room room, LocalDate date) {
        var now = LocalDateTime.now(SCHOOL_ZONE);
        if (date.isBefore(room.start()) || date.isAfter(room.end()) || date.isAfter(now.toLocalDate())) throw bad("Chọn ngày học đã đến trong học kỳ.");
        return roster(room, min(now, date.atTime(LocalTime.MAX)), "a.status", "NULL", """
                LEFT JOIN student_attendance a ON a.student_id=st.id AND a.class_term_id=d.class_term_id AND a.attendance_date=?
                """, date);
    }

    private List<Pupil> conductRows(Room room) {
        return roster(room, min(LocalDateTime.now(SCHOOL_ZONE), room.end().atTime(LocalTime.MAX)), "a.level", "a.comment", """
                LEFT JOIN student_conduct a ON a.student_id=st.id AND a.semester_id=?
                """, room.semesterId());
    }

    private List<Pupil> subjectRows(Room room, int subjectId) {
        return roster(room, min(LocalDateTime.now(SCHOOL_ZONE), room.end().atTime(LocalTime.MAX)), "a.outcome", "NULL", """
                LEFT JOIN student_subject_assessment a ON a.student_id=st.id AND a.semester_subject_id=?
                """, subjectId);
    }

    private List<Pupil> roster(Room room, LocalDateTime at, String value, String comment, String join, Object key) {
        return db.query("SELECT DISTINCT st.id,st.name,"+value+","+comment+"""
                 FROM class_detail d JOIN student st ON st.id=d.student_id
                """ + join + """
                WHERE d.class_term_id=? AND d.valid_from<=? AND (d.valid_to IS NULL OR d.valid_to>?)
                    AND st.deleted_at IS NULL ORDER BY st.name,st.id
                """, (rs,n) -> new Pupil(rs.getInt(1), StudentCode.display(rs.getInt(1)),rs.getString(2),
                rs.getString(3),rs.getString(4)), key,room.id(),at,at);
    }

    private static List<Entry> validate(Entries body, List<Pupil> roster, Set<String> accepted) {
        var rosterIds = new HashSet<>(roster.stream().map(Pupil::id).toList());
        if (body.rows() == null || body.rows().isEmpty() || body.rows().size() > rosterIds.size()) throw bad("Danh sách cần lưu không hợp lệ.");
        for (var row : body.rows()) {
            if (row == null || !rosterIds.remove(row.studentId()) || row.value() == null || !accepted.contains(row.value())
                    || (row.comment() != null && row.comment().length() > 1000)) throw bad("Kiểm tra học sinh, mức đánh giá và độ dài nhận xét.");
        }
        return body.rows();
    }

    private static LocalDateTime min(LocalDateTime first, LocalDateTime second) {
        return first.isBefore(second) ? first : second;
    }

    static <T> ResponseWrapper<T> ok(T data) {
        return new ResponseWrapper<T>().setStatusCode(200).setData(data);
    }
}
