package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.core.StudentCode;
import com.example.smsbe.response.ResponseWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;
import static com.example.smsbe.workflow.AcademicWorkflow.conflict;
import static com.example.smsbe.workflow.HomeroomController.ok;

@RestController
@RequestMapping("/v1/homeroom/{classId}/year-assessment")
public class YearAssessmentController {
    enum Level { FAIL, PASS, FAIR, GOOD }
    enum Result { PROMOTED, COMPLETED, NOT_PROMOTED }
    enum Award { GOOD, EXCELLENT }
    private static final Set<String> COMMENT_SUBJECTS = Set.of("giao duc the chat", "the duc", "nghe thuat", "am nhac", "mi thuat", "my thuat", "noi dung giao duc cua dia phuong", "giao duc dia phuong", "hoat dong trai nghiem huong nghiep");
    record Confirm(boolean attendanceChecked) {}
    record Recheck(Level conduct, Map<String,BigDecimal> scores, Map<String,String> outcomes) {}
    record Retake(String id, String name, boolean numerical) {}
    record Decision(int id, String code, String name, Integer excused, Integer unexcused,
                    Level conduct, Level learning, String result, String award, List<String> missing,
                    boolean needsConduct, List<Retake> retakes) {}
    record Assessment(List<Decision> rows, boolean closed, boolean confirmed, Instant confirmedAt,
                      Map<Integer,Integer> revisions, List<SchoolResults.SubjectOption> subjects,
                      Map<Integer,Set<String>> exemptions, Map<Integer,IndividualReview> individual) {}
    record Presence(int excused, int unexcused) {}
    record Judgment(Level conduct, Level learning, Result result, Award award) {}
    record IndividualReview(Set<String> subjectIds, String reference, Judgment judgment) {}
    record Correction(Integer revision, String reason, Judgment judgment) {}
    record Change(int revision, Instant at, String by, String reason, Decision before, Decision after) {}
    record AcademicRow(int id, String code, String name, Level learning, String award, List<String> missing) {}
    record AcademicReview(List<AcademicRow> rows, boolean closed, boolean confirmed) {}
    private record Saved(Decision decision, Instant at, int revision) {}

    private final JdbcTemplate db;
    private final Access access;
    private final SchoolResults results;
    private final HomeroomController homeroom;
    private final ObjectMapper json;

    YearAssessmentController(JdbcTemplate db, Access access, SchoolResults results, HomeroomController homeroom, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.results = results;
        this.homeroom = homeroom;
        this.json = json;
    }

    @GetMapping
    @Transactional(readOnly = true)
    ResponseWrapper<Assessment> review(@PathVariable int classId) {
        var actor = access.require("HOMEROOM_VIEW");
        var room = homeroom.room(classId, false);
        requireReview(actor, room);
        var assessed = assessment(room);
        return ok(Access.isSchoolWide(actor) && actor.permissions().contains("YEAR_ASSESS_CONFIRM") ? assessed
                : new Assessment(assessed.rows(), assessed.closed(), assessed.confirmed(), assessed.confirmedAt(),
                Map.of(), assessed.subjects(), assessed.exemptions(), Map.of()));
    }

    @GetMapping("/learning")
    @Transactional(readOnly = true)
    ResponseWrapper<AcademicReview> learningReview(@PathVariable int classId) {
        var actor = access.require("HOMEROOM_VIEW");
        var room = homeroom.room(classId, false);
        requireReview(actor, room);
        var assessed = assessment(room, true);
        var rows = assessed.rows().stream().map(row ->
                new AcademicRow(row.id(), row.code(), row.name(), row.learning(), row.award(), row.missing())).toList();
        return ok(new AcademicReview(rows, assessed.closed(), assessed.confirmed()));
    }

    private static void requireReview(Access.Actor actor, HomeroomController.Room room) {
        if (Access.TEACHER.equals(actor.role())) {
            if (!Integer.valueOf(actor.id()).equals(room.teacher())) throw Access.forbidden();
        } else if (!Access.isSchoolWide(actor) || !actor.permissions().contains("REPORT_VIEW")) throw Access.forbidden();
    }

    @PostMapping
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ResponseWrapper<Assessment> confirm(@PathVariable int classId, @RequestBody Confirm input) {
        var actor = access.requireStaff("YEAR_ASSESS_CONFIRM");
        var room = homeroom.room(classId, true);
        var assessment = assessment(room);
        if (assessment.confirmed()) return ok(assessment);
        if (!assessment.closed() || !input.attendanceChecked() || assessment.rows().isEmpty()
                || assessment.rows().stream().anyMatch(row -> !row.missing().isEmpty() || "REVIEW".equals(row.result()))) {
            throw bad("Cần đóng cả hai học kỳ, đối chiếu chuyên cần và xử lý các hồ sơ còn thiếu hoặc chờ đánh giá lại.");
        }
        db.batchUpdate("""
                INSERT INTO year_assessment_decision(class_term_id,student_id,result,confirmed_by) VALUES (?,?,?,?)
                """, assessment.rows().stream().map(row -> new Object[]{classId,row.id(),encode(row),actor.id()}).toList());
        return ok(assessment(room));
    }

    @PutMapping("/{studentId}/recheck")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ResponseWrapper<Boolean> recheck(@PathVariable int classId, @PathVariable int studentId, @RequestBody Recheck input) {
        var actor = access.requireStaff("YEAR_ASSESS_CONFIRM");
        var room = homeroom.room(classId, true);
        var assessment = assessment(room);
        if (!assessment.closed() || assessment.confirmed()) throw bad("Chỉ ghi đánh giá lại sau khi đóng hai học kỳ và trước khi xác nhận.");
        var row = assessment.rows().stream().filter(item -> item.id() == studentId && "REVIEW".equals(item.result()))
                .findFirst().orElseThrow(() -> bad("Học sinh không đang chờ đánh giá lại."));
        if (row.needsConduct() != (input.conduct() != null) || input.scores() == null || input.outcomes() == null)
            throw bad("Cần ghi mức rèn luyện hoặc kết quả môn đúng theo diện đánh giá lại.");
        var numerical = new java.util.HashSet<String>();
        var qualitative = new java.util.HashSet<String>();
        row.retakes().forEach(item -> (item.numerical() ? numerical : qualitative).add(item.id()));
        if (input.conduct() == Level.FAIL) {
            numerical.clear();
            qualitative.clear();
        }
        if (!input.scores().keySet().equals(numerical) || !input.outcomes().keySet().equals(qualitative)
                || input.scores().values().stream().anyMatch(score -> score == null || score.signum()<0 || score.compareTo(BigDecimal.TEN)>0 || score.stripTrailingZeros().scale()>1)
                || input.outcomes().values().stream().anyMatch(value -> !"PASS".equals(value) && !"FAIL".equals(value))) {
            throw bad("Nhập đầy đủ kết quả đánh giá lại theo từng môn. Điểm từ 0 đến 10 và tối đa một chữ số thập phân.");
        }
        db.update("INSERT INTO year_assessment_recheck(class_term_id,student_id,result,recorded_by) VALUES (?,?,?,?)",
                classId, studentId, encode(input), actor.id());
        return ok(true);
    }

    @PutMapping("/{studentId}/individual")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ResponseWrapper<Boolean> individual(@PathVariable int classId, @PathVariable int studentId, @RequestBody IndividualReview input) {
        var actor = access.requireStaff("YEAR_ASSESS_CONFIRM");
        var room = homeroom.room(classId, true);
        var current = assessment(room);
        if (!current.closed() || current.confirmed()) throw conflict("Chỉ ghi kết quả theo kế hoạch cá nhân trước khi xác nhận.");
        if (current.rows().stream().noneMatch(row -> row.id() == studentId)) throw bad("Học sinh không có trong danh sách xét của lớp.");
        var subjects = new HashSet<>(current.subjects().stream().map(SchoolResults.SubjectOption::subjectId).toList());
        var marked = db.queryForList("""
                SELECT DISTINCT ss.subject_id FROM student_subject_assessment a
                JOIN semester_subject ss ON ss.id=a.semester_subject_id JOIN semester s ON s.id=ss.semester_id
                WHERE s.school_year_id=? AND a.student_id=? AND a.outcome='EXEMPT'
                """, String.class, room.yearId(), studentId);
        if (input.subjectIds() == null || input.subjectIds().isEmpty() || !subjects.containsAll(input.subjectIds())
                || !input.subjectIds().containsAll(marked)) {
            throw bad("Chọn các môn được miễn theo kế hoạch cá nhân và đối chiếu các môn đã ghi miễn.");
        }
        String reference = requiredNote(input.reference(), "Ghi số hiệu hoặc căn cứ của kế hoạch giáo dục cá nhân.");
        validateJudgment(input.judgment(), grade(classId));
        db.update("""
                INSERT INTO year_assessment_individual(class_term_id,student_id,review,recorded_by)
                VALUES (?,?,?,?) AS entry ON DUPLICATE KEY UPDATE
                    review=entry.review,recorded_by=entry.recorded_by,recorded_at=CURRENT_TIMESTAMP(6)
                """, classId, studentId, encode(new IndividualReview(input.subjectIds(), reference, input.judgment())), actor.id());
        return ok(true);
    }

    @DeleteMapping("/{studentId}/individual")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ResponseWrapper<Boolean> discardIndividual(@PathVariable int classId, @PathVariable int studentId) {
        access.requireStaff("YEAR_ASSESS_CONFIRM");
        var room = homeroom.room(classId, true);
        if (assessment(room).confirmed()) throw conflict("Kết quả cuối năm đã được xác nhận.");
        db.update("DELETE FROM year_assessment_individual WHERE class_term_id=? AND student_id=?", classId, studentId);
        return ok(true);
    }

    @PutMapping("/{studentId}/correction")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ResponseWrapper<Decision> correct(@PathVariable int classId, @PathVariable int studentId, @RequestBody Correction input) {
        var actor = access.requireStaff("YEAR_ASSESS_CONFIRM");
        var room = homeroom.room(classId, true);
        var saved = db.query("""
                SELECT result,confirmed_at,revision FROM year_assessment_decision
                WHERE class_term_id=? AND student_id=? FOR UPDATE
                """, this::saved, classId, studentId).stream().findFirst()
                .orElseThrow(() -> bad("Học sinh chưa có kết quả cuối năm đã xác nhận."));
        if (input.revision() == null || input.revision() != saved.revision()) {
            throw conflict("Kết quả đã được cập nhật. Hãy tải lại kết quả mới nhất trước khi điều chỉnh.");
        }
        String reason = requiredNote(input.reason(), "Nhập lý do điều chỉnh kết quả.");
        int grade = grade(classId);
        var judgment = input.judgment();
        validateJudgment(judgment, grade);
        var before = saved.decision();
        boolean individual = db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM year_assessment_individual WHERE class_term_id=? AND student_id=?)
                """, Boolean.class, classId, studentId);
        if (!individual) {
            boolean eligible = before.excused() != null && before.unexcused() != null
                    && before.excused() + before.unexcused() <= 45
                    && judgment.conduct() != Level.FAIL && judgment.learning() != Level.FAIL;
            Result expected = eligible ? grade == 12 ? Result.COMPLETED : Result.PROMOTED : Result.NOT_PROMOTED;
            if (judgment.result() != expected) throw bad("Kết quả xét phải phù hợp với mức học tập, rèn luyện và chuyên cần đã chốt.");
            if (judgment.award() == Award.EXCELLENT && !"EXCELLENT".equals(before.award())) {
                var terms = results.loadTerms(room.yearId(), null, studentId);
                var qualifying = terms.stream().filter(term -> term.period().term()==2).flatMap(term -> term.subjects().stream())
                        .filter(subject -> !commentSubject(subject.subjectName()))
                        .map(subject -> SchoolResults.yearAverage(terms, studentId, subject.subjectId()))
                        .filter(score -> score != null && score.compareTo(BigDecimal.valueOf(9))>=0).count();
                if (qualifying<6) throw bad("Danh hiệu Xuất sắc yêu cầu ít nhất 6 môn có điểm cả năm từ 9,0.");
            }
        }
        var after = new Decision(before.id(),before.code(),before.name(),before.excused(),before.unexcused(),
                judgment.conduct(),judgment.learning(),judgment.result().name(),
                judgment.award() == null ? null : judgment.award().name(),before.missing(),before.needsConduct(),before.retakes());
        if (after.equals(before)) throw bad("Kết quả điều chỉnh cần có thay đổi.");
        if ("PROMOTED".equals(before.result()) && judgment.result() != Result.PROMOTED) {
            ensureNoNextYearPlacement(room, studentId);
        }
        int revision = saved.revision() + 1;
        db.update("UPDATE year_assessment_decision SET result=?,revision=? WHERE class_term_id=? AND student_id=?",
                encode(after), revision, classId, studentId);
        db.update("""
                INSERT INTO year_assessment_history
                    (class_term_id,student_id,revision,previous_result,revised_result,reason,revised_by)
                VALUES (?,?,?,?,?,?,?)
                """, classId, studentId, revision, encode(before), encode(after), reason, actor.id());
        return ok(after);
    }

    @GetMapping("/{studentId}/history")
    ResponseWrapper<List<Change>> history(@PathVariable int classId, @PathVariable int studentId) {
        access.requireStaff("YEAR_ASSESS_CONFIRM");
        return ok(db.query("""
                SELECT h.revision,h.revised_at,u.display_name,h.reason,h.previous_result,h.revised_result
                FROM year_assessment_history h JOIN app_user u ON u.id=h.revised_by
                WHERE h.class_term_id=? AND h.student_id=? ORDER BY h.revision DESC
                """, (rs,n) -> new Change(rs.getInt(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4),
                decode(rs.getString(5), Decision.class), decode(rs.getString(6), Decision.class)), classId, studentId));
    }

    private void ensureNoNextYearPlacement(HomeroomController.Room room, int studentId) {
        var terms = db.queryForList("""
                SELECT s.id FROM semester s JOIN school_year y ON y.id=s.school_year_id
                JOIN school_year base ON base.id=? AND LEFT(y.year,4)=RIGHT(base.year,4)
                ORDER BY s.id FOR UPDATE
                """, Integer.class, room.yearId());
        for (int term : terms) {
            if (db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                        WHERE c.semester_id=? AND d.student_id=?)
                    """, Boolean.class, term, studentId)) {
                throw conflict("Học sinh đã có phân lớp năm sau. Cần xử lý phân lớp đó trước khi đổi kết quả lên lớp.");
            }
        }
    }

    private int grade(int classId) {
        return db.queryForObject("SELECT g.grade FROM class_term c JOIN grade g ON g.id=c.grade_id WHERE c.id=?", Integer.class, classId);
    }

    private static String requiredNote(String text, String message) {
        if (text == null || text.isBlank() || text.strip().length() > 1000) throw bad(message + " Tối đa 1.000 ký tự.");
        return text.strip();
    }

    private static void validateJudgment(Judgment judgment, int grade) {
        if (judgment == null || judgment.conduct() == null || judgment.learning() == null || judgment.result() == null) {
            throw bad("Chọn mức rèn luyện, mức học tập và kết quả xét.");
        }
        if ((grade == 12 && judgment.result() == Result.PROMOTED) || (grade != 12 && judgment.result() == Result.COMPLETED)) {
            throw bad("Kết quả xét không phù hợp với khối lớp.");
        }
        if (judgment.award() != null && (judgment.conduct() != Level.GOOD || judgment.learning() != Level.GOOD)) {
            throw bad("Danh hiệu Giỏi hoặc Xuất sắc yêu cầu mức học tập và rèn luyện đều Tốt.");
        }
    }

    private static Decision withJudgment(Decision row, Judgment judgment, List<String> missing) {
        return new Decision(row.id(), row.code(), row.name(), row.excused(), row.unexcused(), judgment.conduct(), judgment.learning(),
                missing.isEmpty() ? judgment.result().name() : "PENDING", judgment.award() == null ? null : judgment.award().name(),
                missing, false, List.of());
    }

    private Saved saved(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Saved(decode(rs.getString(1), Decision.class), rs.getTimestamp(2).toInstant(), rs.getInt(3));
    }

    private Assessment assessment(HomeroomController.Room room) {
        return assessment(room, false);
    }

    private Assessment assessment(HomeroomController.Room room, boolean academicOnly) {
        var saved = db.query("""
                SELECT result,confirmed_at,revision FROM year_assessment_decision WHERE class_term_id=? ORDER BY student_id
                """, this::saved,room.id());
        var individual = new HashMap<Integer,IndividualReview>();
        db.query("SELECT student_id,review FROM year_assessment_individual WHERE class_term_id=?", rs -> {
            individual.put(rs.getInt(1), decode(rs.getString(2), IndividualReview.class));
        }, room.id());
        var subjects = db.query("""
                SELECT ss.subject_id,MAX(ss.subject_name) FROM semester_subject ss JOIN semester s ON s.id=ss.semester_id
                WHERE s.school_year_id=? AND ss.is_active=TRUE GROUP BY ss.subject_id ORDER BY MAX(ss.subject_name)
                """, (rs,n) -> new SchoolResults.SubjectOption(rs.getString(1),rs.getString(2)), room.yearId());
        var exemptions = new HashMap<Integer,Set<String>>();
        individual.forEach((id, plan) -> exemptions.put(id, new HashSet<>(plan.subjectIds())));
        if (!saved.isEmpty()) {
            var revisions = new HashMap<Integer,Integer>();
            saved.forEach(row -> revisions.put(row.decision().id(), row.revision()));
            return new Assessment(saved.stream().map(Saved::decision).toList(), true, true, saved.get(0).at(),
                    revisions, subjects, exemptions, individual);
        }

        var terms = results.loadTerms(room.yearId(), null, null);
        boolean closed = db.queryForObject("SELECT COUNT(*) FROM semester WHERE school_year_id=? AND status='CLOSED'", Integer.class, room.yearId()) == 2;
        var last = terms.stream().filter(t -> t.period().term() == 2).findFirst().orElseThrow(() -> bad("Chưa có học kỳ II."));
        if (room.semesterId() != last.period().id()) throw bad("Chọn lớp của học kỳ II để xét cuối năm.");
        int rosterRoomId = room.id();
        var rosterTerm = last;
        if (academicOnly && "PLANNED".equals(room.semesterStatus())) {
            var first = terms.stream().filter(t -> t.period().term() == 1).findFirst().orElse(null);
            if (first != null) {
                var firstRoom = db.queryForList("""
                        SELECT c1.id FROM class_term c1 JOIN class_term c2
                          ON c1.name=c2.name AND c1.grade_id=c2.grade_id
                        WHERE c1.semester_id=? AND c2.id=?
                        """, Integer.class, first.period().id(), room.id()).stream().findFirst();
                if (firstRoom.isPresent()) {
                    rosterRoomId = firstRoom.get();
                    rosterTerm = first;
                }
            }
        }
        var roster = db.query("""
                SELECT DISTINCT st.id,st.name,g.grade FROM class_detail d JOIN student st ON d.student_id=st.id
                JOIN class_term c ON d.class_term_id=c.id JOIN grade g ON c.grade_id=g.id
                WHERE c.id=? AND st.deleted_at IS NULL ORDER BY st.name,st.id
                """, (rs,n) -> new Object[]{rs.getInt(1),rs.getString(2),rs.getInt(3)},rosterRoomId);
        var conduct = new HashMap<Integer,Level[]>();
        if (!academicOnly) db.query("""
                SELECT a.student_id,s.term,a.level FROM student_conduct a JOIN semester s ON a.semester_id=s.id WHERE s.school_year_id=?
                """, rs -> { conduct.computeIfAbsent(rs.getInt(1), id -> new Level[2])[rs.getInt(2)]=Level.valueOf(rs.getString(3)); }, room.yearId());
        var attendance = new HashMap<Integer,Presence>();
        if (!academicOnly) db.query("""
                SELECT student_id,SUM(status='EXCUSED'),SUM(status='UNEXCUSED') FROM (
                    SELECT a.student_id,a.status,ROW_NUMBER() OVER(PARTITION BY a.student_id,a.attendance_date
                        ORDER BY s.term DESC,a.class_term_id DESC) position
                    FROM student_attendance a JOIN class_term c ON a.class_term_id=c.id JOIN semester s ON c.semester_id=s.id
                    WHERE s.school_year_id=?
                ) per_day WHERE position=1 GROUP BY student_id
                """, rs -> { attendance.put(rs.getInt(1),new Presence(rs.getInt(2),rs.getInt(3))); },room.yearId());
        var outcomes = new HashMap<Integer,HashMap<String,String>>();
        db.query("""
                SELECT a.student_id,ss.subject_id,a.outcome FROM student_subject_assessment a JOIN semester_subject ss ON a.semester_subject_id=ss.id
                WHERE ss.semester_id=?
                """, rs -> { outcomes.computeIfAbsent(rs.getInt(1), id -> new HashMap<>()).put(rs.getString(2),rs.getString(3)); },last.period().id());
        var rosterIds = new HashSet<>(roster.stream().map(student -> (int)student[0]).toList());
        db.query("""
                SELECT a.student_id,ss.subject_id FROM student_subject_assessment a
                JOIN semester_subject ss ON ss.id=a.semester_subject_id JOIN semester s ON s.id=ss.semester_id
                WHERE s.school_year_id=? AND a.outcome='EXEMPT'
                """, rs -> {
            int id = rs.getInt(1);
            if (rosterIds.contains(id)) exemptions.computeIfAbsent(id,key -> new HashSet<>()).add(rs.getString(2));
        }, room.yearId());
        var rechecks = new HashMap<Integer,Recheck>();
        db.query("SELECT student_id,result FROM year_assessment_recheck WHERE class_term_id=?", rs -> {
            rechecks.put(rs.getInt(1), decode(rs.getString(2), Recheck.class));
        },room.id());
        var currentRoster = rosterTerm.roster();
        int currentRoom = rosterRoomId;
        var decisions = roster.stream().filter(student -> {
            var placement = currentRoster.get((int)student[0]);
            return placement != null && placement.roomId() == currentRoom;
        }).map(student -> {
            int id = (int) student[0];
            var levels = conduct.getOrDefault(id,new Level[2]);
            var ratings = outcomes.getOrDefault(id,new HashMap<>());
            var missing = new ArrayList<String>();
            var presence = attendance.get(id);
            var plan = individual.get(id);
            var waived = exemptions.getOrDefault(id, Set.of());
            boolean planReady = plan != null && plan.subjectIds().containsAll(waived);
            if (!academicOnly && planReady) {
                var row = new Decision(id,StudentCode.display(id),(String)student[1],presence == null ? null : presence.excused(),
                        presence == null ? null : presence.unexcused(),null,null,null,null,List.of(),false,List.of());
                return withJudgment(row, plan.judgment(), presence == null ? List.of("Điểm danh") : List.of());
            }
            subjects.stream().filter(subject -> waived.contains(subject.subjectId()))
                    .forEach(subject -> missing.add("Cần xét theo kế hoạch cá nhân: " + subject.subjectName()));
            var scores = new LinkedHashMap<String,BigDecimal>();
            var comments = new LinkedHashMap<String,String>();
            for (var subject : last.subjects()) {
                var rating = ratings.get(subject.subjectId());
                if (waived.contains(subject.subjectId())) continue;
                if (commentSubject(subject.subjectName()) || rating != null) {
                    if (rating == null) missing.add(subject.subjectName());
                    else comments.put(subject.subjectId(),rating);
                } else {
                    var score = SchoolResults.yearAverage(terms,id,subject.subjectId());
                    if (score == null) missing.add(subject.subjectName());
                    else scores.put(subject.subjectId(),score);
                }
            }
            if (scores.size() < 6 && missing.isEmpty()) missing.add("Chưa đủ 6 môn có điểm số để xét theo quy định chung");
            var learning = missing.isEmpty() ? learning(List.copyOf(scores.values()),List.copyOf(comments.values())) : null;
            var recheck = rechecks.get(id);
            if (academicOnly) {
                if (planReady) {
                    learning = plan.judgment().learning();
                    missing.clear();
                } else if (recheck != null && missing.isEmpty()) {
                    scores.putAll(recheck.scores());
                    comments.putAll(recheck.outcomes());
                    learning = learning(List.copyOf(scores.values()),List.copyOf(comments.values()));
                }
                return new Decision(id,StudentCode.display(id),(String)student[1],null,null,null,learning,null,
                        academicAward(learning,scores.values()),List.copyOf(missing),false,List.of());
            }
            var behavior = conduct(levels[0],levels[1]);
            if (behavior == null) missing.add("Rèn luyện hai học kỳ");
            if (presence == null) missing.add("Điểm danh");
            String award = behavior == Level.GOOD ? academicAward(learning,scores.values()) : null;
            boolean needsConduct = behavior == Level.FAIL;
            List<Retake> retakes = learning == Level.FAIL ? last.subjects().stream()
                    .filter(subject -> scores.containsKey(subject.subjectId())
                            ? scores.get(subject.subjectId()).compareTo(BigDecimal.valueOf(5))<0
                            : "FAIL".equals(comments.get(subject.subjectId())))
                    .map(subject -> new Retake(subject.subjectId(),subject.subjectName(),scores.containsKey(subject.subjectId()))).toList() : List.of();
            if (recheck != null && missing.isEmpty()) {
                if (recheck.conduct() != null) behavior = recheck.conduct();
                scores.putAll(recheck.scores());
                comments.putAll(recheck.outcomes());
                learning = learning(List.copyOf(scores.values()),List.copyOf(comments.values()));
            }
            String result = !missing.isEmpty() ? "PENDING" : presence.excused()+presence.unexcused()>45 ? "NOT_PROMOTED"
                    : behavior == Level.FAIL || learning == Level.FAIL ? recheck == null && (needsConduct || !retakes.isEmpty()) ? "REVIEW" : "NOT_PROMOTED"
                    : (int)student[2] == 12 ? "COMPLETED" : "PROMOTED";
            return new Decision(id,StudentCode.display(id),(String)student[1],presence == null ? null : presence.excused(),
                    presence == null ? null : presence.unexcused(),behavior,learning,result,award,List.copyOf(missing),needsConduct,retakes);
        }).toList();
        return new Assessment(decisions,closed,false,null,Map.of(),subjects,exemptions,individual);
    }

    static String academicAward(Level learning, java.util.Collection<BigDecimal> scores) {
        if (learning != Level.GOOD) return null;
        return countAtLeast(List.copyOf(scores),9) >= 6 ? "EXCELLENT" : "GOOD";
    }

    static boolean commentSubject(String name) {
        var plain = Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replace('đ','d').replaceAll("[^a-z0-9]+", " ").strip();
        return COMMENT_SUBJECTS.contains(plain);
    }

    static Level conduct(Level first, Level second) {
        if (first == null || second == null) return null;
        return switch (second) {
            case GOOD -> first.ordinal() >= Level.FAIR.ordinal() ? Level.GOOD : Level.FAIR;
            case FAIR -> first == Level.FAIL ? Level.PASS : Level.FAIR;
            case PASS -> first == Level.GOOD ? Level.FAIR : Level.PASS;
            case FAIL -> Level.FAIL;
        };
    }

    static Level learning(List<BigDecimal> scores, List<String> ratings) {
        var basic = baseLevel(scores,ratings);
        if (basic.ordinal() >= Level.FAIR.ordinal()) return basic;
        int qualifying = 0;
        var amended = new java.util.ArrayList<>(scores);
        for (int i=0;i<scores.size();i++) {
            var original = amended.set(i, BigDecimal.TEN);
            if (baseLevel(amended,ratings).ordinal() >= basic.ordinal()+2) qualifying++;
            amended.set(i,original);
        }
        var comments = new java.util.ArrayList<>(ratings);
        for (int i=0;i<ratings.size();i++) {
            var original = comments.set(i,"PASS");
            if (baseLevel(scores,comments).ordinal() >= basic.ordinal()+2) qualifying++;
            comments.set(i,original);
        }
        return qualifying == 1 ? Level.values()[basic.ordinal()+1] : basic;
    }

    private static Level baseLevel(List<BigDecimal> scores, List<String> ratings) {
        long failed = ratings.stream().filter("FAIL"::equals).count();
        if (failed==0 && countAtLeast(scores,6.5)==scores.size() && countAtLeast(scores,8)>=6) return Level.GOOD;
        if (failed==0 && countAtLeast(scores,5)==scores.size() && countAtLeast(scores,6.5)>=6) return Level.FAIR;
        if (failed<=1 && countAtLeast(scores,3.5)==scores.size() && countAtLeast(scores,5)>=6) return Level.PASS;
        return Level.FAIL;
    }

    private static long countAtLeast(List<BigDecimal> scores, double threshold) {
        var minimum = BigDecimal.valueOf(threshold);
        return scores.stream().filter(score -> score.compareTo(minimum)>=0).count();
    }

    private String encode(Object decision) {
        try { return json.writeValueAsString(decision); }
        catch (JsonProcessingException error) { throw new IllegalStateException(error); }
    }

    private <T> T decode(String value, Class<T> type) {
        try { return json.readValue(value,type); }
        catch (JsonProcessingException error) { throw new IllegalStateException(error); }
    }
}
