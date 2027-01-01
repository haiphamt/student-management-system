package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.Access.Actor;
import com.example.smsbe.core.StudentCode;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AcademicWorkflow {
    public record NewColumn(int classTermId, int semesterSubjectId, int scoreTypeId, int columnNo, LocalDate assessedOn) { }
    public record ScoreEdit(int studentId, BigDecimal score, boolean absentZero) {
        public ScoreEdit(int studentId, BigDecimal score) { this(studentId,score,false); }
    }
    public record ScoreEdits(List<ScoreEdit> entries) { }
    record DraftIssue(int studentId, String message) { }

    static final class DraftValidationException extends RuntimeException {
        private final List<DraftIssue> issues;

        DraftValidationException(List<DraftIssue> issues) {
            super("Có điểm nháp không hợp lệ. Hãy kiểm tra các ô được báo lỗi.");
            this.issues = List.copyOf(issues);
        }

        List<DraftIssue> issues() {
            return issues;
        }
    }

    public record NewRequest(int scoreSheetId, int studentId, BigDecimal proposedScore, String reason) { }
    public record Decision(Boolean approve, String reviewNote) { }
    record Semester(int id, LocalDate starts, LocalDate ends, String status, int scale,
                    BigDecimal passSubject, BigDecimal passTerm, String formula, LocalDateTime gradeEntryDeadline) { }
    record Column(int id, int classId, int subjectId, int semesterId, LocalDate assessedOn, LocalDateTime lockedAt) { }
    record Point(BigDecimal score, int revision) { }
    record PendingRequest(int sheet, int student, int author, int expectedRevision, BigDecimal proposedScore, String status) { }

    private static final String SCOPE = """
            FROM score_sheet ss JOIN class_term ct ON ct.id=ss.class_term_id
            JOIN semester_subject ms ON ms.id=ss.semester_subject_id
            """;
    private static final String STATS_PERMISSIONS = "REPORT_VIEW";
    private static final String INVALID_SCORE = "Điểm nằm trong khoảng từ 0 đến 10 và có tối đa 2 chữ số thập phân.";
    private static final ZoneId SCHOOL_TIME = ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate db;
    private final Access access;

    public AcademicWorkflow(JdbcTemplate db, Access access) {
        this.db = db;
        this.access = access;
    }

    public Map<String, Object> context() {
        Actor actor = access.requireAny("GRADE_VIEW", "GRADE_WRITE", "GRADE_LOCK", "GRADE_REQUEST", "GRADE_APPROVE",
                STATS_PERMISSIONS, "REPORT_PUBLISH");
        boolean teacher = Access.TEACHER.equals(actor.role());
        String teaching = " SELECT 1 FROM teaching_assignment ta WHERE ta.teacher_user_id=? AND ta.is_active=TRUE AND ";
        var semesters = teacher
                ? db.queryForList("""
                    SELECT s.id,s.school_year_id schoolYearId,y.year,s.term+1 term,s.status FROM semester s
                    JOIN school_year y ON y.id=s.school_year_id WHERE EXISTS (
                    """ + teaching + "ta.class_term_id IN (SELECT ct.id FROM class_term ct WHERE ct.semester_id=s.id)) ORDER BY y.year DESC,s.term", actor.id())
                : db.queryForList("""
                    SELECT s.id,s.school_year_id schoolYearId,y.year,s.term+1 term,s.status FROM semester s
                    JOIN school_year y ON y.id=s.school_year_id ORDER BY y.year DESC,s.term
                    """);
        var classes = teacher
                ? db.queryForList("SELECT c.id,c.semester_id semesterId,c.name,g.grade FROM class_term c JOIN grade g ON c.grade_id=g.id WHERE EXISTS(" + teaching + "ta.class_term_id=c.id) ORDER BY name", actor.id())
                : db.queryForList("SELECT c.id,c.semester_id semesterId,c.name,g.grade FROM class_term c JOIN grade g ON c.grade_id=g.id ORDER BY c.name");
        var subjects = teacher
                ? db.queryForList("SELECT id,semester_id semesterId,subject_name name FROM semester_subject s WHERE is_active=TRUE AND qualitative=FALSE AND EXISTS(" + teaching + "ta.semester_subject_id=s.id) ORDER BY name", actor.id())
                : db.queryForList("SELECT id,semester_id semesterId,subject_name name FROM semester_subject WHERE is_active=TRUE AND qualitative=FALSE ORDER BY name");
        var assignments = teacher ? db.queryForList("""
                SELECT class_term_id classTermId,semester_subject_id semesterSubjectId
                FROM teaching_assignment WHERE teacher_user_id=? AND is_active=TRUE
                """, actor.id()) : List.of();
        return Map.of("semesters", semesters, "classes", classes, "subjects", subjects, "assignments", assignments,
                "scoreTypes", db.queryForList("SELECT id,name,weight FROM score_type WHERE is_active=TRUE ORDER BY id"),
                "permissions", actor.permissions());
    }

    @Transactional(readOnly=true)
    public Map<String, Object> gradebook(int classId, int subjectId) {
        Actor actor = access.require("GRADE_VIEW");
        int semesterId = scope(classId, subjectId);
        access.requireTeaching(actor, classId, subjectId);
        var students = db.queryForList("""
                SELECT DISTINCT st.id,st.name,st.source_code sourceCode FROM class_detail cd JOIN student st ON st.id=cd.student_id
                WHERE cd.class_term_id=? AND st.deleted_at IS NULL ORDER BY st.name,st.id
                """, classId);
        var columns = db.queryForList("""
                SELECT id,score_type_id scoreTypeId,applied_type_name typeName,applied_weight weight,
                    column_no columnNo,assessed_on assessedOn,locked_at lockedAt FROM score_sheet
                WHERE class_term_id=? AND semester_subject_id=? ORDER BY score_type_id,column_no
                """, classId, subjectId);
        var details = new LinkedHashMap<Integer, List<Map<String, Object>>>();
        var raw = db.queryForList("""
                SELECT e.score_sheet_id sheetId,e.student_id studentId,e.score,e.revision,e.absent_zero absentZero FROM score_entry e
                JOIN score_sheet ss ON ss.id=e.score_sheet_id WHERE ss.class_term_id=? AND ss.semester_subject_id=?
                ORDER BY e.student_id
                """, classId, subjectId);
        for (var row : raw) {
            int sheet = ((Number) row.remove("sheetId")).intValue();
            details.computeIfAbsent(sheet, k -> new ArrayList<>()).add(row);
        }
        var eligible = new LinkedHashMap<Integer, List<Integer>>();
        db.query("""
                SELECT DISTINCT ss.id,cd.student_id FROM score_sheet ss JOIN class_detail cd ON cd.class_term_id=ss.class_term_id
                WHERE ss.class_term_id=? AND ss.semester_subject_id=?
                    AND cd.valid_from<DATE_ADD(ss.assessed_on, INTERVAL 1 DAY)
                    AND (cd.valid_to IS NULL OR cd.valid_to>ss.assessed_on)
                """, row -> {
            eligible.computeIfAbsent(row.getInt(1), ignored -> new ArrayList<>()).add(row.getInt(2));
        }, classId, subjectId);
        for (var c : columns) {
            int id = ((Number)c.get("id")).intValue();
            c.put("entries", details.getOrDefault(id, List.of()));
            c.put("eligibleStudentIds", eligible.getOrDefault(id, List.of()));
        }
        Semester semester = semester(semesterId, false);
        var roster=AcademicReports.classMarks(db,semesterId,classId,AcademicReports.asOf(semester,LocalDateTime.now(SCHOOL_TIME)));
        var rules=db.queryForList("""
                SELECT score_type_id scoreTypeId,type_name name,weight,best_count bestCount,group_average groupAverage
                FROM class_grading_rule WHERE class_term_id=? AND semester_subject_id=? ORDER BY score_type_id
                """,classId,subjectId);
        for (var student:students) {
            int id=((Number)student.get("id")).intValue();
            student.put("studentCode",StudentCode.display(id));
            var marks = roster.marks().getOrDefault(id, Map.of());
            var subject = List.of(new AcademicReports.Subject(subjectId,BigDecimal.ONE));
            var result = AcademicReports.studentScore(subject, marks, semester.scale(), true, entryClosed(semester));
            boolean exempt = roster.applicable(id,subject).isEmpty();
            student.put("subjectAverage",exempt ? null : result.score());
            student.put("finalized", result.finalized());
            student.put("selected",marks.getOrDefault(subjectId,List.of()).stream()
                    .filter(m -> m.bestCount()>0 && m.score()!=null).map(AcademicReports.Mark::sheetId).toList());
        }
        LocalDateTime now = LocalDateTime.now(SCHOOL_TIME);
        LocalDateTime cutoff = semester.gradeEntryDeadline();
        boolean reached = cutoff != null && !now.isBefore(cutoff);
        boolean closed = "CLOSED".equals(semester.status()) || reached;
        long remaining = cutoff == null ? 0 : Duration.between(now, cutoff).toMillis();
        var missingRequired = AssessmentPlan.missing(db, semesterId, classId, semester.ends()).stream()
                .filter(slot -> slot.subjectId() == subjectId).toList();
        return record("rules",rules, "starts",semester.starts(),"ends",semester.ends(),
                "previous", Access.TEACHER.equals(actor.role()) && !closed ? previousRules(classId, subjectId, actor.id()) : List.of(),"requirements",AssessmentPlan.read(db,subjectId),"students", students, "columns", columns, "missingRequired", missingRequired, "gradeEntryDeadline", semester.gradeEntryDeadline(),
                "deadlineReached", reached, "entryClosed", closed,
                "entryOpen", "OPEN".equals(semester.status()) && !closed,
                "gradeDeadlineRemainingMs", Math.max(remaining, 0));
    }

    // Only the same teacher's earlier assignment for this class and subject. Never copy marks or dates.
    private List<Map<String,Object>> previousRules(int room,int subject,int teacher) {
        return db.queryForList("""
                WITH source AS (
                    SELECT c.id roomId,m.id subjectId,y.year,s.term+1 term
                    FROM teaching_assignment a JOIN class_term c ON c.id=a.class_term_id
                    JOIN semester_subject m ON m.id=a.semester_subject_id
                    JOIN semester s ON s.id=c.semester_id JOIN school_year y ON y.id=s.school_year_id
                    JOIN class_term target ON target.id=? JOIN semester_subject course ON course.id=?
                    JOIN semester dest ON dest.id=target.semester_id
                    WHERE a.teacher_user_id=? AND a.is_active AND s.end_date<dest.start_date
                      AND c.name=target.name AND m.subject_id=course.subject_id AND m.semester_id=c.semester_id
                    ORDER BY s.end_date DESC LIMIT 1
                )
                SELECT p.year,p.term,b.score_type_id scoreTypeId,MAX(b.applied_type_name) name,
                       MAX(b.column_no) attempts,MAX(b.applied_weight) weight,r.best_count bestCount,r.group_average groupAverage
                FROM source p JOIN score_sheet b ON b.class_term_id=p.roomId AND b.semester_subject_id=p.subjectId
                LEFT JOIN class_grading_rule r ON r.class_term_id=p.roomId AND r.semester_subject_id=p.subjectId
                    AND r.score_type_id=b.score_type_id
                GROUP BY p.year,p.term,b.score_type_id,r.best_count,r.group_average ORDER BY b.score_type_id
                """,room,subject,teacher);
    }

    public record RuleInput(int classTermId, int semesterSubjectId, Integer scoreTypeId, String name,
                            BigDecimal weight, Integer bestCount, int attempts, LocalDate assessedOn, boolean groupAverage) {}

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void configureRules(List<RuleInput> inputs) {
        if (inputs==null || inputs.isEmpty() || inputs.size()>60 || inputs.stream().anyMatch(java.util.Objects::isNull))
            throw bad("Chọn các loại kiểm tra cần áp dụng.");
        var first = inputs.get(0);
        var types = new HashSet<Integer>();
        for (RuleInput rule : inputs) {
            if (rule.classTermId()!=first.classTermId() || rule.semesterSubjectId()!=first.semesterSubjectId())
                throw bad("Chỉ áp dụng cho một lớp và một môn mỗi lần.");
            if (!types.add(configure(rule))) throw bad("Loại kiểm tra bị trùng.");
        }
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int configure(RuleInput input) {
        var actor = access.require("GRADE_WRITE");
        if (!Access.TEACHER.equals(actor.role())) throw Access.forbidden();
        int room=input.classTermId(), subject=input.semesterSubjectId();
        var term = semester(scope(room,subject),true);
        access.requireTeaching(actor,room,subject);
        openForGrades(term);
        requireNumericSubject(subject);
        if (input.weight()==null || input.weight().signum()<=0 || input.weight().scale()>3
                || input.weight().compareTo(new BigDecimal("100000"))>=0)
            throw bad("Hệ số phải dương, nhỏ hơn 100000 và có tối đa 3 chữ số thập phân.");
        if (input.attempts()<1 || input.attempts()>AssessmentPlan.MAX_COLUMNS)
            throw bad("Số lần kiểm tra phải từ 1 đến 30.");
        Integer type = input.scoreTypeId();
        if (type==null) {
            String name=input.name()==null ? "" : input.name().strip();
            if (name.isEmpty() || name.length()>100) throw bad("Nhập tên loại kiểm tra từ 1 đến 100 ký tự.");
            // Reuse the catalogue key without publishing a teacher's type as a school default.
            db.update("INSERT INTO score_type(name,weight,is_active) VALUES(?,?,FALSE) ON DUPLICATE KEY UPDATE id=id",
                    name,input.weight());
            type = db.queryForObject("SELECT id FROM score_type WHERE name=?",Integer.class,name);
        }
        String name=one("SELECT name FROM score_type WHERE id=?", (rs,i)->rs.getString(1), type);
        int min=db.queryForObject("""
                SELECT COALESCE(MAX(required_count),1) FROM assessment_requirement
                WHERE semester_subject_id=? AND score_type_id=?
                """,Integer.class,subject,type);
        var existing=db.queryForList("""
                SELECT column_no FROM score_sheet WHERE class_term_id=? AND semester_subject_id=? AND score_type_id=?
                """,Integer.class,room,subject,type);
        if (existing.stream().anyMatch(n->n>input.attempts())) throw conflict("Không thể bỏ cột điểm đã tạo.");
        Integer best=input.bestCount();
        if (input.attempts()<min || best!=null && (best<min || best>input.attempts()))
            throw bad("Cần lấy ít nhất "+min+" điểm và không vượt quá số lần kiểm tra.");
        db.update("""
                INSERT INTO class_grading_rule(class_term_id,semester_subject_id,score_type_id,type_name,weight,best_count,group_average)
                VALUES(?,?,?,?,?,?,?) AS incoming ON DUPLICATE KEY UPDATE
                type_name=incoming.type_name,weight=incoming.weight,best_count=incoming.best_count,group_average=incoming.group_average
                """,room,subject,type,name,input.weight(),best,input.groupAverage());
        db.update("""
                UPDATE score_sheet SET applied_weight=? WHERE class_term_id=? AND semester_subject_id=? AND score_type_id=?
                """,input.weight(),room,subject,type);
        for(int number=1;number<=input.attempts();number++) {
            if (!existing.contains(number)) create(new NewColumn(room,subject,type,number,input.assessedOn()));
        }
        return type;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int create(NewColumn input) {
        Actor actor = access.require("GRADE_WRITE");
        int semesterId = scope(input.classTermId(), input.semesterSubjectId());
        access.requireTeaching(actor, input.classTermId(), input.semesterSubjectId());
        Semester semester = semester(semesterId, true);
        openForGrades(semester);
        requireNumericSubject(input.semesterSubjectId());
        if (input.columnNo()<=0 || input.columnNo()>AssessmentPlan.MAX_COLUMNS || input.assessedOn()==null || input.assessedOn().isBefore(semester.starts())
                || input.assessedOn().isAfter(semester.ends())) throw bad("Chọn số cột và ngày kiểm tra trong học kỳ.");
        var type = one("""
                SELECT COALESCE(r.type_name,t.name),COALESCE(r.weight,t.weight) FROM score_type t
                LEFT JOIN class_grading_rule r ON r.score_type_id=t.id AND r.class_term_id=? AND r.semester_subject_id=?
                WHERE t.id=? AND (t.is_active=TRUE OR r.score_type_id IS NOT NULL)
                """, (rs,i) ->
                Map.of("name",rs.getString(1),"weight",rs.getBigDecimal(2)), input.classTermId(), input.semesterSubjectId(), input.scoreTypeId());
        if (db.queryForObject("""
                SELECT COUNT(*) FROM score_sheet WHERE class_term_id=? AND semester_subject_id=? AND score_type_id=? AND column_no=?
                """, Integer.class, input.classTermId(), input.semesterSubjectId(), input.scoreTypeId(), input.columnNo())>0) {
            throw conflict("Số cột đã có trong loại kiểm tra này.");
        }
        // Single-column entry uses the same default as the plan editor. Preserve explicit choices and historical multi-column rules.
        if (List.of("Giữa kỳ","Cuối kỳ").contains(type.get("name"))) {
            db.update("""
                    INSERT INTO class_grading_rule(class_term_id,semester_subject_id,score_type_id,type_name,weight,group_average)
                    SELECT ?,?,?,?,?,TRUE FROM DUAL WHERE
                    (SELECT COUNT(*) FROM score_sheet WHERE class_term_id=? AND semester_subject_id=? AND score_type_id=?)<2
                    ON DUPLICATE KEY UPDATE group_average=class_grading_rule.group_average
                    """,input.classTermId(),input.semesterSubjectId(),input.scoreTypeId(),type.get("name"),type.get("weight"),
                    input.classTermId(),input.semesterSubjectId(),input.scoreTypeId());
        }
        return insert("""
                INSERT INTO score_sheet(class_term_id,semester_subject_id,score_type_id,column_no,assessed_on,applied_type_name,applied_weight)
                VALUES(?,?,?,?,?,?,?)
                """, input.classTermId(), input.semesterSubjectId(), input.scoreTypeId(), input.columnNo(), input.assessedOn(),
                type.get("name"), type.get("weight"));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void draft(int sheet, ScoreEdits changes) {
        Actor actor = access.require("GRADE_WRITE");
        Column column = column(sheet);
        access.requireTeaching(actor, column.classId(), column.subjectId());
        openForGrades(semester(column.semesterId(), true));
        column = column(sheet, true);
        if (column.lockedAt()!=null) throw conflict("Cột điểm đã chốt. Hãy gửi đơn sửa điểm.");
        if (changes.entries()==null || changes.entries().size()>200) throw bad("Danh sách điểm không hợp lệ.");
        var roster = new HashSet<>(eligible(column));
        var seen = new HashSet<Integer>();
        var issues = new LinkedHashMap<Integer, DraftIssue>();
        for (var item : changes.entries()) {
            if (item == null) throw bad("Mỗi học sinh chỉ xuất hiện một lần và phải thuộc lớp vào ngày kiểm tra.");
            int studentId = item.studentId();
            if (!seen.add(studentId)) {
                issues.put(studentId, new DraftIssue(studentId, "Học sinh xuất hiện nhiều lần trong cùng cột điểm."));
            } else if (!roster.contains(studentId)) {
                issues.put(studentId, new DraftIssue(studentId, "Học sinh phải thuộc lớp vào ngày kiểm tra."));
            } else if (item.absentZero() && (item.score()==null || item.score().signum()!=0)) {
                issues.put(studentId,new DraftIssue(studentId,"Chỉ xác nhận vắng tính 0 khi điểm bằng 0."));
            } else if (item.score() != null && !validScore(item.score())) {
                issues.put(studentId, new DraftIssue(studentId, INVALID_SCORE));
            }
        }
        if (!issues.isEmpty()) throw new DraftValidationException(new ArrayList<>(issues.values()));

        for (var item : changes.entries()) {
            if (item.score()==null) {
                db.update("DELETE FROM score_entry WHERE score_sheet_id=? AND student_id=?", sheet,item.studentId());
            } else {
                db.update("""
                        INSERT INTO score_entry(score_sheet_id,student_id,score,absent_zero) VALUES(?,?,?,?) AS incoming
                        ON DUPLICATE KEY UPDATE
                            revision=score_entry.revision+IF(score_entry.score<>incoming.score OR score_entry.absent_zero<>incoming.absent_zero,1,0),
                            score=incoming.score,absent_zero=incoming.absent_zero
                        """, sheet,item.studentId(),item.score(),item.absentZero());
            }
        }
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void lock(int sheet) {
        Actor actor = access.require("GRADE_LOCK");
        Column before = column(sheet);
        access.requireTeaching(actor, before.classId(), before.subjectId());
        Semester semester = semester(before.semesterId(), true);
        openForGrades(semester);
        if (semester.gradeEntryDeadline() != null) throw conflict("Các cột điểm sẽ tự chốt khi đến hạn nhập điểm.");
        Column column = column(sheet, true);
        if (column.lockedAt()!=null) return;
        List<Integer> students = eligible(column);
        var entered = new HashSet<>(db.queryForList("SELECT student_id FROM score_entry WHERE score_sheet_id=?", Integer.class, sheet));
        if (students.isEmpty() || entered.isEmpty()) throw conflict("Chưa có điểm để công bố.");
        if (!entered.equals(new HashSet<>(students))) {
            // An optional extra attempt need not be taken by pupils who already have enough published scores.
            var covered = new HashSet<>(db.queryForList("""
                    SELECT e.student_id FROM score_sheet current_sheet
                    JOIN class_grading_rule r ON r.class_term_id=current_sheet.class_term_id
                      AND r.semester_subject_id=current_sheet.semester_subject_id AND r.score_type_id=current_sheet.score_type_id
                    JOIN score_sheet other ON other.class_term_id=r.class_term_id AND other.semester_subject_id=r.semester_subject_id
                      AND other.score_type_id=r.score_type_id AND other.locked_at IS NOT NULL
                    JOIN score_entry e ON e.score_sheet_id=other.id
                    WHERE current_sheet.id=? AND r.best_count IS NOT NULL
                    GROUP BY e.student_id,r.best_count HAVING COUNT(*)>=r.best_count
                    """,Integer.class,sheet));
            covered.addAll(entered);
            if (!covered.containsAll(students)) throw conflict("Còn học sinh thiếu điểm bắt buộc. Hãy nhập đủ trước khi công bố.");
        }
        db.update("UPDATE score_sheet SET locked_at=?,locked_by_user_id=? WHERE id=?", LocalDateTime.now(),actor.id(),sheet);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int request(NewRequest input) {
        Actor actor = access.require("GRADE_REQUEST");
        Column before = column(input.scoreSheetId());
        access.requireTeaching(actor,before.classId(),before.subjectId());
        Semester semester = semester(before.semesterId(), true);
        Column column = column(input.scoreSheetId(),true);
        if (!finalGrade(column, semester)) throw conflict("Chỉ gửi đơn cho điểm đã chốt hoặc đã hết hạn nhập.");
        if (!eligible(column).contains(input.studentId())) throw bad("Học sinh phải thuộc lớp vào ngày kiểm tra.");
        BigDecimal target = checkedScore(input.proposedScore());
        String reason = checkedText(input.reason(), true);
        Point old = point(input.scoreSheetId(),input.studentId());
        if (old.score() != null && target.compareTo(old.score())==0) throw bad("Điểm đề nghị phải khác điểm hiện tại.");
        if (db.queryForObject("""
                SELECT COUNT(*) FROM score_change_request WHERE score_sheet_id=? AND student_id=? AND status='PENDING'
                """, Integer.class,input.scoreSheetId(),input.studentId())>0) throw conflict("Điểm này đã có đơn đang chờ duyệt.");
        return insert("""
                INSERT INTO score_change_request(score_sheet_id,student_id,requested_by_user_id,expected_revision,proposed_score,reason,requested_at)
                VALUES(?,?,?,?,?,?,?)
                """, input.scoreSheetId(),input.studentId(),actor.id(),old.revision(),target,reason,LocalDateTime.now());
    }

    public List<Map<String, Object>> requests() {
        Actor actor = access.requireAny("GRADE_APPROVE","GRADE_REQUEST");
        boolean reviewer = isReviewer(actor);
        String query = """
                SELECT cr.id,cr.score_sheet_id scoreSheetId,cr.student_id studentId,st.name studentName,
                    ms.subject_name subjectName,ct.name className,author.display_name requestedBy,reviewer.display_name reviewedBy,
                    CASE WHEN h.request_id IS NOT NULL THEN h.old_score ELSE e.score END currentScore,cr.proposed_score proposedScore,cr.status,cr.reason,
                    cr.review_note reviewNote,cr.requested_at requestedAt,cr.reviewed_at reviewedAt
                FROM score_change_request cr JOIN score_sheet ss ON ss.id=cr.score_sheet_id
                JOIN class_term ct ON ct.id=ss.class_term_id JOIN semester_subject ms ON ms.id=ss.semester_subject_id
                JOIN student st ON st.id=cr.student_id JOIN app_user author ON author.id=cr.requested_by_user_id
                LEFT JOIN score_entry e ON e.score_sheet_id=cr.score_sheet_id AND e.student_id=cr.student_id
                LEFT JOIN app_user reviewer ON reviewer.id=cr.reviewed_by_user_id
                LEFT JOIN score_change_history h ON h.request_id=cr.id
                """;
        return reviewer ? db.queryForList(query+" ORDER BY cr.requested_at DESC,cr.id DESC")
                : db.queryForList(query+" WHERE cr.requested_by_user_id=? ORDER BY cr.requested_at DESC,cr.id DESC",actor.id());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void review(int id, Decision decision) {
        Actor actor = access.require("GRADE_APPROVE");
        if (!isReviewer(actor)) throw Access.forbidden();
        if (decision.approve()==null) throw bad("Hãy chọn duyệt hoặc từ chối đơn.");
        int sheet=one("SELECT score_sheet_id FROM score_change_request WHERE id=?",(rs,n)->rs.getInt(1),id);
        Column before = column(sheet);
        Semester semester = semester(before.semesterId(), true);
        Column column = column(sheet,true);
        var pending=one("""
                SELECT score_sheet_id,student_id,requested_by_user_id,expected_revision,proposed_score,status
                FROM score_change_request WHERE id=? FOR UPDATE
                """,(rs,n)->new PendingRequest(rs.getInt(1),rs.getInt(2),rs.getInt(3),rs.getInt(4),rs.getBigDecimal(5),rs.getString(6)),id);
        if (pending.author()==actor.id()) throw bad("Người gửi không thể duyệt đơn của mình.");
        if (!"PENDING".equals(pending.status())) throw conflict("Đơn đã được xử lý.");
        LocalDateTime now=LocalDateTime.now();
        if (decision.approve()) {
            Point old=point(pending.sheet(),pending.student());
            if (!finalGrade(column, semester) || pending.expectedRevision()!=old.revision()
                    || !eligible(column).contains(pending.student())) {
                throw conflict("Điểm đã thay đổi từ lúc gửi đơn. Hãy từ chối đơn này và yêu cầu gửi lại.");
            }
            if (old.revision() == 0) {
                db.update("INSERT INTO score_entry(score_sheet_id,student_id,score) VALUES(?,?,?)",
                        pending.sheet(),pending.student(),pending.proposedScore());
            } else {
                db.update("UPDATE score_entry SET score=?,absent_zero=FALSE,revision=revision+1 WHERE score_sheet_id=? AND student_id=?",
                        pending.proposedScore(),pending.sheet(),pending.student());
            }
            db.update("INSERT INTO score_change_history(request_id,old_score,new_score,applied_at) VALUES(?,?,?,?)",
                    id,old.score(),pending.proposedScore(),now);
        }
        db.update("UPDATE score_change_request SET status=?,reviewed_by_user_id=?,reviewed_at=?,review_note=? WHERE id=?",
                decision.approve()?"APPROVED":"REJECTED",actor.id(),now,checkedText(decision.reviewNote(),false),id);
    }

    public List<Map<String, Object>> history(int classId, int subjectId) {
        Actor actor=access.require("GRADE_VIEW");
        scope(classId, subjectId);
        access.requireTeaching(actor,classId,subjectId);
        return db.queryForList("""
                SELECT h.id,h.request_id requestId,cr.student_id studentId,st.name studentName,ss.id scoreSheetId,
                    ss.column_no columnNo,ss.applied_type_name typeName,h.old_score oldScore,h.new_score newScore,
                    author.display_name requestedBy,reviewer.display_name reviewedBy,cr.reason,h.applied_at appliedAt
                FROM score_change_history h JOIN score_change_request cr ON cr.id=h.request_id
                JOIN score_sheet ss ON ss.id=cr.score_sheet_id JOIN student st ON st.id=cr.student_id
                JOIN app_user author ON cr.requested_by_user_id=author.id JOIN app_user reviewer ON cr.reviewed_by_user_id=reviewer.id
                WHERE ss.class_term_id=? AND ss.semester_subject_id=? ORDER BY h.applied_at DESC,h.id DESC
                """,classId,subjectId);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> ownGrades() {
        Actor actor=access.require("SELF_VIEW");
        if (!Access.STUDENT.equals(actor.role()) || actor.studentId()==null) throw Access.forbidden();
        return studentHistory(actor.studentId());
    }

    @Transactional(readOnly=true)
    public Map<String,Object> historyForStudent(int pupil) {
        access.requireStaff("STUDENT_VIEW");
        return studentHistory(pupil);
    }

    private Map<String,Object> studentHistory(int pupil) {
        var student=db.query("SELECT id,name,gender,dob,address,email,admitted_on admittedOn,status FROM student WHERE id=? AND deleted_at IS NULL",
                (rs,n)->record("id",rs.getInt("id"),"name",rs.getString("name"),"gender",rs.getString("gender"),
                        "dob",rs.getObject("dob",LocalDate.class),"address",rs.getString("address"),"email",rs.getString("email"),
                        "admittedOn",rs.getObject("admittedOn",LocalDate.class),"status",rs.getString("status")),pupil)
                .stream().findFirst().orElseThrow(Access::forbidden);
        var now = LocalDateTime.now(SCHOOL_TIME);
        var classes = db.queryForList("""
                SELECT sy.id yearId,sy.year,s.term+1 term,ct.id classTermId,s.id semesterId,ct.name className,
                       g.grade,teacher.display_name homeroomTeacher
                FROM class_detail d JOIN class_term ct ON ct.id=d.class_term_id
                JOIN semester s ON s.id=ct.semester_id JOIN school_year sy ON sy.id=s.school_year_id
                JOIN grade g ON g.id=ct.grade_id LEFT JOIN app_user teacher ON teacher.id=ct.homeroom_teacher_id
                WHERE d.student_id=? AND s.status<>'PLANNED' AND
                """ + SchoolResults.ACTIVE_AT_TERM_END_OR_NOW + """
                ORDER BY sy.is_current DESC,sy.year DESC,s.term DESC,d.valid_from DESC
                """, pupil, now, now);
        for (var placement : classes) {
            int classId = ((Number) placement.get("classTermId")).intValue();
            int semesterId = ((Number) placement.get("semesterId")).intValue();
            var period = semester(semesterId, false);
            var at = AcademicReports.asOf(period, now);
            var roster = AcademicReports.classMarks(db, semesterId, classId, at, !entryClosed(period));
            placement.put("size",roster.names().size());
            placement.put("standing",AcademicReports.standings(db,period,roster).get(pupil));
            placement.put("absences", db.queryForList("""
                    SELECT attendance_date dayOfAbsence,status FROM student_attendance
                    WHERE class_term_id=? AND student_id=? AND attendance_date<=? AND status IN ('EXCUSED','UNEXCUSED')
                    ORDER BY attendance_date DESC
                    """,classId,pupil,at.toLocalDate()));
            placement.put("decision",db.queryForList("""
                    SELECT JSON_VALUE(d.result,'$.learning') learning,JSON_VALUE(d.result,'$.conduct') conduct,
                           JSON_VALUE(d.result,'$.result') outcome,JSON_VALUE(d.result,'$.award') award,
                           (SELECT c.name FROM class_detail n JOIN class_term c ON c.id=n.class_term_id
                            JOIN semester t ON t.id=c.semester_id JOIN school_year y ON y.id=t.school_year_id
                            WHERE n.student_id=d.student_id AND t.term=0 AND n.valid_to IS NULL
                              AND LEFT(y.year,4)+0=LEFT(sy.year,4)+1 ORDER BY n.valid_from DESC LIMIT 1) nextClass
                    FROM year_assessment_decision d JOIN class_term ct ON ct.id=d.class_term_id
                    JOIN semester s ON s.id=ct.semester_id JOIN school_year sy ON sy.id=s.school_year_id
                    WHERE s.term=1 AND sy.id=? AND d.student_id=?
                    """,placement.get("yearId"),pupil).stream().findFirst().orElse(null));
            placement.put("attendance",db.queryForMap("""
                    SELECT COUNT(*) recorded, SUM(status='EXCUSED') excused, SUM(status='UNEXCUSED') unexcused
                    FROM student_attendance WHERE class_term_id=? AND student_id=? AND attendance_date<=?
                    """,classId,pupil,at.toLocalDate()));
            if ("CLOSED".equals(period.status())) {
                placement.put("conduct",db.queryForList("""
                        SELECT level,comment FROM student_conduct WHERE semester_id=? AND student_id=?
                        """,semesterId,pupil).stream().findFirst().orElse(null));
            }
            placement.put("subjects", ownClassSubjects(pupil, classId, semesterId, period, roster));
        }
        return Map.of("student",student,"classes",classes,"grades",db.queryForList("""
                SELECT sy.year,s.term+1 term,ss.id sheetId,ss.class_term_id classTermId,ms.id subjectId,ms.subject_name subjectName,ss.applied_type_name scoreType,
                    ss.column_no columnNo,e.score,e.absent_zero absentZero,ss.applied_weight weight,COALESCE(r.group_average,0) groupAverage,r.best_count bestCount
                FROM score_sheet ss
                LEFT JOIN class_grading_rule r ON r.class_term_id=ss.class_term_id AND r.semester_subject_id=ss.semester_subject_id
                  AND r.score_type_id=ss.score_type_id
                JOIN class_detail d ON d.class_term_id=ss.class_term_id
                    AND d.valid_from<DATE_ADD(ss.assessed_on, INTERVAL 1 DAY)
                    AND (d.valid_to IS NULL OR d.valid_to>ss.assessed_on)
                LEFT JOIN score_entry e ON e.score_sheet_id=ss.id AND e.student_id=d.student_id
                JOIN semester_subject ms ON ms.id=ss.semester_subject_id JOIN semester s ON s.id=ms.semester_id
                JOIN school_year sy ON sy.id=s.school_year_id WHERE d.student_id=? AND ms.is_active=TRUE AND s.status<>'PLANNED' AND ss.assessed_on<=DATE(TIMESTAMPADD(HOUR,7,UTC_TIMESTAMP()))
                  AND (ss.locked_at IS NOT NULL OR s.status='CLOSED'
                      OR s.grade_entry_deadline<=TIMESTAMPADD(HOUR,7,UTC_TIMESTAMP()))
                ORDER BY sy.year DESC,s.term,ms.subject_name,ss.score_type_id,ss.column_no
                """,pupil));
    }

    private List<Map<String,Object>> ownClassSubjects(int pupil, int classId, int semesterId, Semester period,
                                                      AcademicReports.ClassMarks roster) {
        var subjects = db.queryForList("""
                SELECT id,subject_name name,qualitative FROM semester_subject
                WHERE semester_id=? AND is_active=TRUE ORDER BY subject_name,id
                """, semesterId);
        var teachers = new LinkedHashMap<Integer,List<String>>();
        db.query("""
                SELECT a.semester_subject_id,teacher.display_name FROM teaching_assignment a
                JOIN app_user teacher ON teacher.id=a.teacher_user_id
                WHERE a.class_term_id=? AND a.is_active=TRUE ORDER BY teacher.display_name,teacher.id
                """, rs -> {
            teachers.computeIfAbsent(rs.getInt(1), key -> new ArrayList<>()).add(rs.getString(2));
        }, classId);
        boolean closed = entryClosed(period);
        var outcomes = new HashMap<Integer,String>();
        if (closed) db.query("""
                SELECT a.semester_subject_id,a.outcome FROM student_subject_assessment a
                JOIN semester_subject ss ON ss.id=a.semester_subject_id WHERE ss.semester_id=? AND a.student_id=?
                """, rs -> { outcomes.put(rs.getInt(1), rs.getString(2)); }, semesterId, pupil);
        var marks = roster.marks().getOrDefault(pupil, Map.of());
        for (var subject : subjects) {
            int id = ((Number) subject.get("id")).intValue();
            subject.put("teachers", teachers.getOrDefault(id, List.of()));
            String outcome = outcomes.get(id);
            subject.put("outcome", outcome);
            boolean qualitative = Boolean.TRUE.equals(subject.get("qualitative"));
            var columns = marks.getOrDefault(id, List.of());
            subject.put("selected",columns.stream().filter(m -> m.bestCount()>0 && m.score()!=null)
                    .map(AcademicReports.Mark::sheetId).toList());
            boolean scored = !columns.isEmpty() && columns.stream().allMatch(mark ->
                    mark.score() != null && !mark.uncreated() && (closed || mark.locked()));
            if (scored && !qualitative && outcome == null) {
                var score = AcademicReports.studentScore(List.of(new AcademicReports.Subject(id, BigDecimal.ONE)),
                        marks, period.scale(), true, closed).score();
                subject.put("average", score);
                subject.put("outcome", score.compareTo(period.passSubject()) >= 0 ? "PASS" : "FAIL");
            }
        }
        return subjects;
    }

    int scope(int classId, int subjectId) {
        return one("""
                SELECT ct.semester_id FROM class_term ct JOIN semester_subject ms ON ms.semester_id=ct.semester_id
                WHERE ct.id=? AND ms.id=?
                """,(rs,n)->rs.getInt(1),classId,subjectId);
    }

    void requireNumericSubject(int subjectId) {
        boolean qualitative = db.queryForList("SELECT qualitative FROM semester_subject WHERE id=? AND is_active=TRUE", Boolean.class,
                subjectId).stream().findFirst().orElseThrow(() -> bad("Môn học đã lưu trữ trong học kỳ này."));
        if (qualitative) {
            throw bad("Môn này được đánh giá bằng nhận xét. Hãy nhập kết quả Đạt hoặc Chưa đạt.");
        }
    }

    Semester semester(int id, boolean lock) {
        return one("""
                SELECT id,start_date,end_date,status,score_scale,subject_pass_score,term_pass_score,subject_formula,grade_entry_deadline
                FROM semester WHERE id=?
                """+(lock?" FOR UPDATE":""),(rs,n)->new Semester(rs.getInt(1),rs.getObject(2,LocalDate.class),
                        rs.getObject(3,LocalDate.class),rs.getString(4),rs.getInt(5),rs.getBigDecimal(6),rs.getBigDecimal(7),rs.getString(8),
                        rs.getObject(9, LocalDateTime.class)),id);
    }

    private Column column(int sheet) { return column(sheet,false); }

    private Column column(int sheet, boolean lock) {
        return one("SELECT ss.id,ss.class_term_id,ss.semester_subject_id,ct.semester_id,ss.assessed_on,ss.locked_at "+SCOPE+
                "WHERE ss.id=?"+(lock?" FOR UPDATE":""),(rs,n)->new Column(rs.getInt(1),rs.getInt(2),rs.getInt(3),rs.getInt(4),
                rs.getObject(5,LocalDate.class),rs.getObject(6,LocalDateTime.class)),sheet);
    }

    private Point point(int sheet,int student) {
        return db.query("SELECT score,revision FROM score_entry WHERE score_sheet_id=? AND student_id=? FOR UPDATE",
                (rs,n)->new Point(rs.getBigDecimal(1),rs.getInt(2)),sheet,student)
                .stream().findFirst().orElseGet(() -> new Point(null, 0));
    }

    private List<Integer> eligible(Column column) {
        return db.queryForList("""
                SELECT DISTINCT student_id FROM class_detail WHERE class_term_id=? AND valid_from<?
                AND (valid_to IS NULL OR valid_to>?)
                """,Integer.class,column.classId(),column.assessedOn().plusDays(1).atStartOfDay(),column.assessedOn().atStartOfDay());
    }

    <T> T one(String sql, RowMapper<T> mapper, Object... args) {
        return db.query(sql,mapper,args).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy dữ liệu phù hợp."));
    }

    int insert(String sql, Object... args) {
        var key=new GeneratedKeyHolder();
        db.update(connection -> {
            var statement=connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i=0;i<args.length;i++) statement.setObject(i+1,args[i]);
            return statement;
        }, key);
        return key.getKey().intValue();
    }

    private static boolean isReviewer(Actor actor) {
        return actor.permissions().contains("GRADE_APPROVE") && Access.isSchoolWide(actor);
    }

    private static void openForGrades(Semester semester) {
        if (deadlineReached(semester)) throw conflict("Đã hết hạn nhập điểm. Hãy gửi đề nghị sửa điểm.");
        if (!"OPEN".equals(semester.status())) throw conflict("Học kỳ chưa mở hoặc đã đóng.");
    }

    static boolean deadlineReached(Semester semester) {
        return semester.gradeEntryDeadline() != null && !LocalDateTime.now(SCHOOL_TIME).isBefore(semester.gradeEntryDeadline());
    }

    static boolean entryClosed(Semester semester) {
        return "CLOSED".equals(semester.status()) || deadlineReached(semester);
    }

    private static boolean finalGrade(Column column, Semester semester) {
        return column.lockedAt() != null || entryClosed(semester);
    }

    private static BigDecimal checkedScore(BigDecimal value) {
        if (value == null || !validScore(value)) throw bad(INVALID_SCORE);
        return value;
    }

    private static boolean validScore(BigDecimal value) {
        return value.signum() >= 0 && value.compareTo(BigDecimal.TEN) <= 0 && value.stripTrailingZeros().scale() <= 2;
    }

    private static String checkedText(String value, boolean required) {
        String cleaned=value==null?"":value.strip();
        if (cleaned.length()>500 || (required && cleaned.isEmpty())) throw bad("Nhập lý do từ 1 đến 500 ký tự hoặc ghi chú tối đa 500 ký tự.");
        return cleaned.isEmpty()?null:cleaned;
    }

    static Map<String,Object> record(Object... values) {
        var row=new LinkedHashMap<String,Object>();
        for(int i=0;i<values.length;i+=2) row.put((String)values[i],values[i+1]);
        return row;
    }

    static ResponseStatusException bad(String message) {return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
    static ResponseStatusException conflict(String message) {return new ResponseStatusException(HttpStatus.CONFLICT,message);}
}
