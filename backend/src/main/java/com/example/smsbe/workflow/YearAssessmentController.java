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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;
import static com.example.smsbe.workflow.HomeroomController.ok;

@RestController
@RequestMapping("/v1/homeroom/{classId}/year-assessment")
public class YearAssessmentController {
    enum Level { FAIL, PASS, FAIR, GOOD }
    private static final Set<String> COMMENT_SUBJECTS = Set.of("giao duc the chat", "the duc", "nghe thuat", "am nhac", "mi thuat", "my thuat", "noi dung giao duc cua dia phuong", "giao duc dia phuong", "hoat dong trai nghiem huong nghiep");
    record Confirm(boolean attendanceChecked) {}
    record Recheck(Level conduct, Map<String,BigDecimal> scores, Map<String,String> outcomes) {}
    record Retake(String id, String name, boolean numerical) {}
    record Decision(int id, String code, String name, Integer excused, Integer unexcused,
                    Level conduct, Level learning, String result, String award, List<String> missing,
                    boolean needsConduct, List<Retake> retakes) {}
    record Assessment(List<Decision> rows, boolean closed, boolean confirmed, Instant confirmedAt) {}
    record Presence(int excused, int unexcused) {}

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
        if (Access.TEACHER.equals(actor.role())) {
            if (!Integer.valueOf(actor.id()).equals(room.teacher())) throw Access.forbidden();
        } else if (!actor.permissions().contains("REPORT_VIEW")) throw Access.forbidden();
        return ok(assessment(room));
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

    private Assessment assessment(HomeroomController.Room room) {
        var saved = db.query("""
                SELECT result,confirmed_at FROM year_assessment_decision WHERE class_term_id=? ORDER BY student_id
                """, (rs,n) -> new Object[]{decode(rs.getString(1), Decision.class), rs.getTimestamp(2).toInstant()},room.id());
        if (!saved.isEmpty()) return new Assessment(saved.stream().map(row -> (Decision) row[0]).toList(), true, true,
                (Instant)saved.get(0)[1]);

        var terms = results.loadTerms(room.yearId(), null, null);
        boolean closed = db.queryForObject("SELECT COUNT(*) FROM semester WHERE school_year_id=? AND status='CLOSED'", Integer.class, room.yearId()) == 2;
        var last = terms.stream().filter(t -> t.period().term() == 2).findFirst().orElseThrow(() -> bad("Chưa có học kỳ II."));
        if (room.semesterId() != last.period().id()) throw bad("Chọn lớp của học kỳ II để xét cuối năm.");
        var roster = db.query("""
                SELECT DISTINCT st.id,st.name,g.grade FROM class_detail d JOIN student st ON d.student_id=st.id
                JOIN class_term c ON d.class_term_id=c.id JOIN grade g ON c.grade_id=g.id
                WHERE c.id=? AND st.deleted_at IS NULL ORDER BY st.name,st.id
                """, (rs,n) -> new Object[]{rs.getInt(1),rs.getString(2),rs.getInt(3)},room.id());
        var conduct = new HashMap<Integer,Level[]>();
        db.query("""
                SELECT a.student_id,s.term,a.level FROM student_conduct a JOIN semester s ON a.semester_id=s.id WHERE s.school_year_id=?
                """, rs -> { conduct.computeIfAbsent(rs.getInt(1), id -> new Level[2])[rs.getInt(2)]=Level.valueOf(rs.getString(3)); }, room.yearId());
        var attendance = new HashMap<Integer,Presence>();
        db.query("""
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
        var rechecks = new HashMap<Integer,Recheck>();
        db.query("SELECT student_id,result FROM year_assessment_recheck WHERE class_term_id=?", rs -> {
            rechecks.put(rs.getInt(1), decode(rs.getString(2), Recheck.class));
        },room.id());
        return new Assessment(roster.stream().filter(student -> {
            var placement = last.roster().get((int)student[0]);
            return placement != null && placement.roomId() == room.id();
        }).map(student -> {
            int id = (int) student[0];
            var levels = conduct.getOrDefault(id,new Level[2]);
            var ratings = outcomes.getOrDefault(id,new HashMap<>());
            var missing = new java.util.ArrayList<String>();
            var scores = new LinkedHashMap<String,BigDecimal>();
            var comments = new LinkedHashMap<String,String>();
            for (var subject : last.subjects()) {
                var rating = ratings.get(subject.subjectId());
                if ("EXEMPT".equals(rating)) {
                    missing.add("Cần xét riêng môn miễn: " + subject.subjectName());
                    continue;
                }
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
            var behavior = conduct(levels[0],levels[1]);
            if (behavior == null) missing.add("Rèn luyện hai học kỳ");
            var presence = attendance.get(id);
            if (presence == null) missing.add("Điểm danh");
            String award = learning == Level.GOOD && behavior == Level.GOOD
                    ? countAtLeast(List.copyOf(scores.values()),9) >= 6 ? "EXCELLENT" : "GOOD" : null;
            boolean needsConduct = behavior == Level.FAIL;
            List<Retake> retakes = learning == Level.FAIL ? last.subjects().stream()
                    .filter(subject -> scores.containsKey(subject.subjectId())
                            ? scores.get(subject.subjectId()).compareTo(BigDecimal.valueOf(5))<0
                            : "FAIL".equals(comments.get(subject.subjectId())))
                    .map(subject -> new Retake(subject.subjectId(),subject.subjectName(),scores.containsKey(subject.subjectId()))).toList() : List.of();
            var recheck = rechecks.get(id);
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
        }).toList(),closed,false,null);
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
