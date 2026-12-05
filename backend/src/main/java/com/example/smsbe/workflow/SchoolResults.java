package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.Access.Actor;
import com.example.smsbe.core.StudentCode;
import com.example.smsbe.workflow.AcademicReports.Mark;
import com.example.smsbe.workflow.AcademicReports.Subject;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;

@Service
public class SchoolResults {
    public record Year(int id, String year, boolean current) { }
    public record Period(int id, int schoolYearId, int term) { }
    public record Periods(List<Year> years, List<Period> semesters) { }
    public record Classroom(int gradeId, int grade, String className) { }
    public record SubjectOption(String subjectId, String subjectName) { }
    public record YearRow(int gradeId, int grade, String className, int total, int complete, int missing,
                          BigDecimal completionRate, BigDecimal average) { }
    public record YearReport(int schoolYearId, String year, List<Classroom> classes, List<SubjectOption> subjects,
                             List<YearRow> rows, int total, int complete, int missing,
                             BigDecimal completionRate, BigDecimal average) { }
    public record DecisionTotals(int confirmed, int good, int excellent, int promoted, int completed, int notPromoted) {
        DecisionTotals plus(DecisionTotals other) {
            return new DecisionTotals(confirmed+other.confirmed, good+other.good, excellent+other.excellent,
                    promoted+other.promoted, completed+other.completed, notPromoted+other.notPromoted);
        }
    }
    public record DecisionGroup(Integer grade, String className, DecisionTotals totals) { }
    public record DecisionReport(List<DecisionGroup> classes, List<DecisionGroup> grades, DecisionTotals total) { }
    public record PupilOption(int id, String name, String className) {
        @JsonProperty("studentCode")
        public String studentCode() { return StudentCode.display(id); }
    }
    public record PupilPage(List<PupilOption> content, long totalItems) { }
    public record SlipTerm(int semesterId, int term, String className) { }
    public record SubjectResult(String subjectId, String subjectName, BigDecimal semester1,
                                BigDecimal semester2, BigDecimal annualAverage, String semester1Outcome,
                                String semester2Outcome, String annualOutcome) { }
    public record Slip(int studentId, String studentCode, String studentName, int schoolYearId, String year,
                       Integer semesterId, List<SlipTerm> terms, List<SubjectResult> subjects) { }

    record Placement(int roomId, Classroom classroom) { }
    record GradeKey(int studentId, int roomId, int semesterSubjectId) { }
    record Term(Period period, Map<Integer, Placement> roster, List<SubjectOption> subjects,
                Map<Integer, Map<String, BigDecimal>> scores) { }

    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String ACTIVE_AT_TERM_END_OR_NOW = """
            d.valid_from <= LEAST(?, TIMESTAMP(s.end_date, '23:59:59.999999')) AND
            (d.valid_to IS NULL OR d.valid_to > LEAST(?, TIMESTAMP(s.end_date, '23:59:59.999999')))
            """;
    private static final String PICKER = """
            WITH roster AS (
              SELECT st.id,st.name,c.name class_name,ROW_NUMBER() OVER (
                  PARTITION BY st.id ORDER BY s.term DESC,d.valid_from DESC,d.id DESC) rn
              FROM class_detail d JOIN student st ON st.id=d.student_id
              JOIN class_term c ON c.id=d.class_term_id JOIN semester s ON s.id=c.semester_id
              WHERE s.school_year_id=? AND st.deleted_at IS NULL AND (st.id=? OR st.name LIKE ? ESCAPE '!') AND
            """ + ACTIVE_AT_TERM_END_OR_NOW + ") ";

    private final JdbcTemplate db;
    private final Access access;
    private final AcademicWorkflow workflow;

    public SchoolResults(JdbcTemplate db, Access access, AcademicWorkflow workflow) {
        this.db = db;
        this.access = access;
        this.workflow = workflow;
    }

    @Transactional(readOnly = true)
    public Periods periods() {
        Actor actor = access.requireAny("REPORT_VIEW", "SELF_VIEW");
        var periods = Access.isSchoolWide(actor) && actor.permissions().contains("REPORT_VIEW")
                ? db.query("SELECT id,school_year_id,term FROM semester ORDER BY school_year_id DESC,term", SchoolResults::period)
                : ownPeriods(requireStudent(actor));
        var years = db.query("SELECT id,year,is_current FROM school_year ORDER BY year DESC",
                (rs, i) -> new Year(rs.getInt(1), rs.getString(2), rs.getBoolean(3)));
        if (Access.STUDENT.equals(actor.role())) {
            var allowed = periods.stream().map(Period::schoolYearId).collect(java.util.stream.Collectors.toSet());
            years = years.stream().filter(y -> allowed.contains(y.id())).toList();
        }
        return new Periods(years, periods);
    }

    @Transactional(readOnly = true)
    public PupilPage pupils(int schoolYearId, String keyword, int page, int size) {
        access.requireStaff("REPORT_VIEW");
        if (schoolYearId < 1 || keyword.length() > 255 || page < 0 || size < 1 || size > 50) {
            throw bad("Thông tin tìm học sinh không hợp lệ.");
        }
        LocalDateTime now = LocalDateTime.now(SCHOOL_ZONE);
        String query = keyword.strip();
        Integer code = StudentCode.generatedId(query);
        String name = code == null ? "%" + query.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%" : null;
        var pupils = db.query(PICKER + "SELECT id,name,class_name FROM roster WHERE rn=1 ORDER BY name,id LIMIT ? OFFSET ?",
                (rs, i) -> new PupilOption(rs.getInt(1), rs.getString(2), rs.getString(3)),
                schoolYearId, code, name, now, now, size, (long) page * size);
        long count = db.queryForObject(PICKER + "SELECT COUNT(*) FROM roster WHERE rn=1", Long.class,
                schoolYearId, code, name, now, now);
        return new PupilPage(pupils, count);
    }

    @Transactional(readOnly = true)
    public YearReport report(int yearId, Integer gradeId, String className, String subjectId) {
        access.requireStaff("REPORT_VIEW");
        String year = yearName(yearId);
        var classes = db.query("""
                SELECT DISTINCT g.id,g.grade,c.name FROM class_term c JOIN grade g ON c.grade_id=g.id
                JOIN semester s ON c.semester_id=s.id WHERE s.school_year_id=? ORDER BY g.grade,c.name
                """, (rs, i) -> new Classroom(rs.getInt(1), rs.getInt(2), rs.getString(3)), yearId);
        var terms = loadTerms(yearId, null, null);
        var subjects = subjectsOf(terms);
        var scoredSubjects = subjects.stream().filter(subject -> !YearAssessmentController.commentSubject(subject.subjectName())).toList();
        if (subjectId != null && subjects.stream().noneMatch(s -> s.subjectId().equals(subjectId))) {
            throw bad("Môn học không được áp dụng trong năm học đã chọn.");
        }
        var roomOfPupil = latestPlacement(terms);
        var group = new LinkedHashMap<Classroom, Counts>();
        for (var classroom : classes) {
            if ((gradeId == null || classroom.gradeId() == gradeId) && (className == null || classroom.className().equals(className))) {
                group.put(classroom, new Counts());
            }
        }
        var overall = new Counts();
        roomOfPupil.forEach((id, classroom) -> {
            var counts = group.get(classroom);
            if (counts == null) return;
            BigDecimal average = subjectId == null ? null : yearAverage(terms, id, subjectId);
            boolean complete = subjectId != null ? average != null : !scoredSubjects.isEmpty()
                    && scoredSubjects.stream().allMatch(s -> yearAverage(terms, id, s.subjectId()) != null);
            counts.add(complete, average);
            overall.add(complete, average);
        });
        var rows = group.entrySet().stream().map(e -> e.getValue().row(e.getKey())).toList();
        return new YearReport(yearId, year, classes, scoredSubjects, rows, overall.total, overall.complete,
                overall.total - overall.complete, overall.rate(), overall.average());
    }

    @Transactional(readOnly = true)
    public DecisionReport decisions(int yearId, Integer gradeId, String className) {
        access.requireStaff("REPORT_VIEW");
        yearName(yearId);
        var classes = db.query("""
                SELECT g.grade,c.name,COUNT(*),
                    SUM(JSON_UNQUOTE(JSON_EXTRACT(d.result,'$.award'))='GOOD'),
                    SUM(JSON_UNQUOTE(JSON_EXTRACT(d.result,'$.award'))='EXCELLENT'),
                    SUM(JSON_UNQUOTE(JSON_EXTRACT(d.result,'$.result'))='PROMOTED'),
                    SUM(JSON_UNQUOTE(JSON_EXTRACT(d.result,'$.result'))='COMPLETED'),
                    SUM(JSON_UNQUOTE(JSON_EXTRACT(d.result,'$.result'))='NOT_PROMOTED')
                FROM year_assessment_decision d JOIN class_term c ON c.id=d.class_term_id
                JOIN grade g ON g.id=c.grade_id JOIN semester s ON s.id=c.semester_id
                WHERE s.school_year_id=? AND s.term=1 AND (? IS NULL OR g.id=?) AND (? IS NULL OR c.name=?)
                GROUP BY g.grade,c.name ORDER BY g.grade,c.name
                """, (rs,n) -> new DecisionGroup(rs.getInt(1),rs.getString(2),
                new DecisionTotals(rs.getInt(3),rs.getInt(4),rs.getInt(5),rs.getInt(6),rs.getInt(7),rs.getInt(8))),
                yearId, gradeId, gradeId, className, className);
        var grades = new LinkedHashMap<Integer,DecisionTotals>();
        classes.forEach(row -> grades.merge(row.grade(), row.totals(), DecisionTotals::plus));
        var total = grades.values().stream().reduce(new DecisionTotals(0,0,0,0,0,0), DecisionTotals::plus);
        return new DecisionReport(classes, grades.entrySet().stream()
                .map(entry -> new DecisionGroup(entry.getKey(),null,entry.getValue())).toList(), total);
    }

    @Transactional(readOnly = true)
    public Slip studentSlip(int studentId, int schoolYearId, Integer semesterId) {
        access.requireStaff("REPORT_VIEW");
        return slip(studentId, schoolYearId, semesterId);
    }

    @Transactional(readOnly = true)
    public Slip ownSlip(int schoolYearId, Integer semesterId) {
        return slip(requireStudent(access.require("SELF_VIEW")), schoolYearId, semesterId);
    }

    private Slip slip(int studentId, int yearId, Integer semesterId) {
        String year = yearName(yearId);
        String name = workflow.one("SELECT name FROM student WHERE id=? AND deleted_at IS NULL", (rs, i) -> rs.getString(1), studentId);
        var terms = loadTerms(yearId, semesterId, studentId);
        var slipTerms = terms.stream().filter(t -> t.roster().containsKey(studentId)).map(t -> new SlipTerm(
                t.period().id(), t.period().term(), t.roster().get(studentId).classroom().className())).toList();
        if (slipTerms.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Học sinh chưa có lớp trong kỳ báo cáo.");
        var physicalEducation = new LinkedHashMap<Integer,String>();
        db.query("""
                SELECT s.term+1,a.outcome FROM student_subject_assessment a
                JOIN semester_subject ss ON ss.id=a.semester_subject_id JOIN semester s ON s.id=ss.semester_id
                WHERE s.school_year_id=? AND (? IS NULL OR s.id=?) AND a.student_id=?
                  AND ss.is_active=TRUE AND ss.subject_id='GDTC'
                  AND (s.status='CLOSED' OR s.grade_entry_deadline<=?)
                """, rs -> { physicalEducation.put(rs.getInt(1),rs.getString(2)); },
                yearId, semesterId, semesterId, studentId, LocalDateTime.now(SCHOOL_ZONE));
        var subjectResults = subjectsOf(terms).stream().map(s -> {
            BigDecimal first = score(terms, 1, studentId, s.subjectId());
            BigDecimal second = score(terms, 2, studentId, s.subjectId());
            boolean pe = "GDTC".equals(s.subjectId());
            String firstOutcome = pe ? physicalEducation.get(1) : null;
            String secondOutcome = pe ? physicalEducation.get(2) : null;
            String annualOutcome = firstOutcome == null || secondOutcome == null ? null : secondOutcome;
            return new SubjectResult(s.subjectId(), s.subjectName(), first, second, annualAverage(first, second),
                    firstOutcome, secondOutcome, annualOutcome);
        }).toList();
        return new Slip(studentId, StudentCode.display(studentId), name, yearId, year, semesterId, slipTerms, subjectResults);
    }

    private String yearName(int yearId) {
        return workflow.one("SELECT year FROM school_year WHERE id=?", (rs, i) -> rs.getString(1), yearId);
    }

    private List<Period> ownPeriods(int studentId) {
        LocalDateTime now = LocalDateTime.now(SCHOOL_ZONE);
        return db.query("""
                SELECT DISTINCT s.id,s.school_year_id,s.term FROM semester s JOIN class_term c ON c.semester_id=s.id
                JOIN class_detail d ON c.id=d.class_term_id JOIN student st ON st.id=d.student_id
                WHERE st.id=? AND st.deleted_at IS NULL AND
                """ + ACTIVE_AT_TERM_END_OR_NOW + " ORDER BY s.school_year_id DESC,s.term",
                SchoolResults::period, studentId, now, now);
    }

    private static int requireStudent(Actor actor) {
        if (!Access.STUDENT.equals(actor.role()) || actor.studentId() == null) throw Access.forbidden();
        return actor.studentId();
    }

    private static Period period(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Period(rs.getInt(1), rs.getInt(2), rs.getInt(3) + 1);
    }

    List<Term> loadTerms(int yearId, Integer semesterId, Integer studentId) {
        var periods = db.query("""
                SELECT id,school_year_id,term FROM semester WHERE school_year_id=? AND (? IS NULL OR id=?) ORDER BY term
                """, SchoolResults::period, yearId, semesterId, semesterId);
        if (semesterId != null && periods.isEmpty()) throw bad("Học kỳ không thuộc năm học đã chọn.");
        LocalDateTime now = LocalDateTime.now(SCHOOL_ZONE);
        return periods.stream().map(p -> loadTerm(p, studentId, now)).toList();
    }

    private Term loadTerm(Period period, Integer studentId, LocalDateTime now) {
        int semesterId = period.id();
        var semester = workflow.semester(semesterId, false);
        var at = AcademicReports.asOf(semester, now);
        var roster = new LinkedHashMap<Integer, Placement>();
        db.query("""
                SELECT st.id,c.id room_id,g.id grade_id,g.grade,c.name
                FROM class_detail d JOIN student st ON st.id=d.student_id
                JOIN class_term c ON c.id=d.class_term_id JOIN grade g ON c.grade_id=g.id
                WHERE c.semester_id=? AND st.deleted_at IS NULL AND (? IS NULL OR st.id=?)
                  AND d.valid_from<=? AND (d.valid_to IS NULL OR d.valid_to>?)
                ORDER BY d.valid_from,d.id
                """, rs -> {
            roster.put(rs.getInt(1), new Placement(rs.getInt(2), new Classroom(rs.getInt(3), rs.getInt(4), rs.getString(5))));
        }, semesterId, studentId, studentId, at, at);
        var subjectById = new LinkedHashMap<Integer, SubjectOption>();
        db.query("SELECT id,subject_id,subject_name FROM semester_subject WHERE semester_id=? AND is_active=TRUE ORDER BY subject_name,id", rs -> {
            subjectById.put(rs.getInt(1), new SubjectOption(rs.getString(2), rs.getString(3)));
        }, semesterId);
        var marks = new LinkedHashMap<GradeKey, List<Mark>>();
        if (!roster.isEmpty()) db.query("""
                SELECT DISTINCT ss.id,d.student_id,c.id room_id,ss.semester_subject_id,ss.applied_weight,e.score,
                    ss.locked_at IS NOT NULL locked
                FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                JOIN score_sheet ss ON ss.class_term_id=c.id
                LEFT JOIN score_entry e ON e.score_sheet_id=ss.id AND e.student_id=d.student_id
                WHERE c.semester_id=? AND (? IS NULL OR d.student_id=?)
                  AND d.valid_from<=? AND (d.valid_to IS NULL OR d.valid_to>?)
                  AND ss.assessed_on<=? AND d.valid_from<DATE_ADD(ss.assessed_on, INTERVAL 1 DAY)
                  AND (d.valid_to IS NULL OR d.valid_to>ss.assessed_on)
                """, rs -> {
            int pupilId = rs.getInt(2);
            int roomId = rs.getInt(3);
            int subjectId = rs.getInt(4);
            var placing = roster.get(pupilId);
            if (placing != null && placing.roomId() == roomId && subjectById.containsKey(subjectId)) {
                marks.computeIfAbsent(new GradeKey(pupilId, roomId, subjectId), ignored -> new ArrayList<>())
                        .add(new Mark(pupilId, subjectId, rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBoolean(7)));
            }
        }, semesterId, studentId, studentId, at, at, at.toLocalDate());

        var scores = new LinkedHashMap<Integer, Map<String, BigDecimal>>();
        boolean entryClosed = AcademicWorkflow.entryClosed(semester);
        marks.forEach((key, columns) -> {
            int subjectId = key.semesterSubjectId();
            var score = AcademicReports.studentScore(List.of(new Subject(subjectId, BigDecimal.ONE)),
                    Map.of(subjectId, columns), semester.scale(), true, entryClosed);
            if (!score.missing() && score.finalized()) {
                scores.computeIfAbsent(key.studentId(), ignored -> new LinkedHashMap<>())
                        .put(subjectById.get(subjectId).subjectId(), score.score());
            }
        });
        return new Term(period, roster, List.copyOf(subjectById.values()), scores);
    }

    static Map<Integer, Classroom> latestPlacement(List<Term> terms) {
        var latest = new LinkedHashMap<Integer, Classroom>();
        terms.stream().sorted(Comparator.comparingInt(t -> t.period().term())).forEach(t ->
                t.roster().forEach((id, placement) -> latest.put(id, placement.classroom())));
        return latest;
    }

    private static List<SubjectOption> subjectsOf(List<Term> terms) {
        var latest = new LinkedHashMap<String, SubjectOption>();
        terms.forEach(t -> t.subjects().forEach(s -> latest.put(s.subjectId(), s)));
        return latest.values().stream().sorted(Comparator.comparing(SubjectOption::subjectName)).toList();
    }

    private static BigDecimal score(List<Term> terms, int term, int pupil, String subject) {
        for (Term data : terms) {
            if (data.period().term() == term) return data.scores().getOrDefault(pupil, Map.of()).get(subject);
        }
        return null;
    }

    static BigDecimal yearAverage(List<Term> terms, int pupil, String subject) {
        return annualAverage(score(terms, 1, pupil, subject), score(terms, 2, pupil, subject));
    }

    static BigDecimal annualAverage(BigDecimal first, BigDecimal second) {
        if (first == null || second == null) return null;
        return first.add(second.multiply(BigDecimal.valueOf(2))).divide(BigDecimal.valueOf(3), 1, RoundingMode.HALF_UP);
    }

    static final class Counts {
        int total;
        int complete;
        int scored;
        BigDecimal sum = BigDecimal.ZERO;

        void add(boolean hasCompleteResults, BigDecimal average) {
            total++;
            if (hasCompleteResults) complete++;
            if (average != null) {
                sum = sum.add(average);
                scored++;
            }
        }

        BigDecimal rate() {
            return total == 0 ? null : BigDecimal.valueOf(complete * 100L).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        }

        BigDecimal average() {
            return scored == 0 ? null : sum.divide(BigDecimal.valueOf(scored), 1, RoundingMode.HALF_UP);
        }

        YearRow row(Classroom c) {
            return new YearRow(c.gradeId(), c.grade(), c.className(), total, complete, total - complete, rate(), average());
        }
    }
}
