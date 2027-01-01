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
import java.util.Set;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;

@Service
public class SchoolResults {
    public record Year(int id, String year, boolean current) { }
    public record Period(int id, int schoolYearId, int term, String status) { }
    public record Periods(List<Year> years, List<Period> semesters) { }
    public record Classroom(int gradeId, int grade, String className) { }
    public record SubjectOption(String subjectId, String subjectName, boolean qualitative) {
        SubjectOption(String subjectId, String subjectName) { this(subjectId, subjectName, false); }
    }
    public record YearRow(int gradeId, int grade, String className, int total, int complete, int missing,
                          BigDecimal completionRate, BigDecimal average) { }
    public record YearPupil(int studentId, String studentCode, String name, int grade, String className,
                            boolean complete, BigDecimal average, List<String> missingFirst, List<String> missingSecond) { }
    public record YearReport(int schoolYearId, String year, List<Classroom> classes, List<SubjectOption> subjects,
                             List<YearRow> rows, int total, int complete, int missing,
                             BigDecimal completionRate, BigDecimal average, List<YearPupil> students) { }
    public record DecisionPupil(int studentId, String studentCode, String name, int grade, String className,
                                String learning, String conduct, String award, String result,
                                Integer excused, Integer unexcused) { }
    public record DecisionTotals(int confirmed, int good, int excellent, int promoted, int completed, int notPromoted,
                                 int learningGood, int fair, int pass, int fail, int unrated) {
        static DecisionTotals count(List<DecisionPupil> students) {
            int good=0, excellent=0, promoted=0, completed=0, notPromoted=0;
            int learningGood=0, fair=0, pass=0, fail=0, unrated=0;
            for (DecisionPupil student : students) {
                if ("GOOD".equals(student.award())) good++;
                if ("EXCELLENT".equals(student.award())) excellent++;
                if ("PROMOTED".equals(student.result())) promoted++;
                if ("COMPLETED".equals(student.result())) completed++;
                if ("NOT_PROMOTED".equals(student.result())) notPromoted++;
                switch (java.util.Objects.toString(student.learning(), "")) {
                    case "GOOD" -> learningGood++;
                    case "FAIR" -> fair++;
                    case "PASS" -> pass++;
                    case "FAIL" -> fail++;
                    default -> unrated++;
                }
            }
            return new DecisionTotals(students.size(),good,excellent,promoted,completed,notPromoted,
                    learningGood,fair,pass,fail,unrated);
        }
    }
    public record DecisionGroup(Integer grade, String className, DecisionTotals totals) { }
    public record DecisionReport(List<DecisionGroup> classes, List<DecisionGroup> grades, DecisionTotals total,
                                 List<DecisionPupil> students) { }
    public record PupilOption(int id, String name, String className) {
        @JsonProperty("studentCode")
        public String studentCode() { return StudentCode.display(id); }
    }
    public record PupilPage(List<PupilOption> content, long totalItems) { }
    public record SlipTerm(int semesterId, int term, String className) { }
    public record SubjectResult(String subjectId, String subjectName, BigDecimal semester1,
                                BigDecimal semester2, BigDecimal annualAverage, String semester1Outcome,
                                String semester2Outcome, String annualOutcome) { }
    public record Conduct(String level, String comment) { }
    public record Slip(int studentId, String studentCode, String studentName, int schoolYearId, String year,
                       Integer semesterId, List<SlipTerm> terms, List<SubjectResult> subjects,
                       DecisionPupil decision, String projectedLearning, Conduct conduct) { }

    record Placement(int roomId, Classroom classroom, String name) { }
    record GradeKey(int studentId, int roomId, int semesterSubjectId) { }
    record Term(Period period, Map<Integer, Placement> roster, List<SubjectOption> subjects,
                Map<Integer, Map<String, BigDecimal>> scores) { }

    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final String ACTIVE_AT_TERM_END_OR_NOW = """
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
                ? db.query("SELECT id,school_year_id,term,status FROM semester ORDER BY school_year_id DESC,term", SchoolResults::period)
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
        var scoredSubjects = subjects.stream().filter(subject -> !subject.qualitative()).toList();
        if (subjectId != null && scoredSubjects.stream().noneMatch(s -> s.subjectId().equals(subjectId))) {
            throw bad("Môn học không được áp dụng trong năm học đã chọn.");
        }
        var roomOfPupil = latestPlacement(terms);
        var group = new LinkedHashMap<Classroom, Counts>();
        for (var classroom : classes) {
            if ((gradeId == null || classroom.gradeId() == gradeId) && (className == null || classroom.className().equals(className))) {
                group.put(classroom, new Counts());
            }
        }
        var applicable = scoredSubjects.stream().filter(s -> subjectId == null || subjectId.equals(s.subjectId())).toList();
        var students = new ArrayList<YearPupil>();
        var overall = new Counts();
        roomOfPupil.forEach((id, classroom) -> {
            var counts = group.get(classroom);
            if (counts == null) return;
            BigDecimal average = subjectId == null ? null : yearAverage(terms, id, subjectId);
            var first = missingSubjects(terms, id, 1, applicable);
            var second = missingSubjects(terms, id, 2, applicable);
            boolean complete = !applicable.isEmpty() && first.isEmpty() && second.isEmpty();
            String name = terms.stream().map(t -> t.roster().get(id)).filter(java.util.Objects::nonNull)
                    .findFirst().orElseThrow().name();
            students.add(new YearPupil(id, StudentCode.display(id), name, classroom.grade(), classroom.className(),
                    complete, average, first, second));
            counts.add(complete, average);
            overall.add(complete, average);
        });
        var rows = group.entrySet().stream().map(e -> e.getValue().row(e.getKey())).toList();
        return new YearReport(yearId, year, classes, scoredSubjects, rows, overall.total, overall.complete,
                overall.total - overall.complete, overall.rate(), overall.average(), students);
    }

    static List<String> missingSubjects(List<Term> terms, int pupil, int term, List<SubjectOption> subjects) {
        return subjects.stream().filter(s -> score(terms, term, pupil, s.subjectId()) == null)
                .map(SubjectOption::subjectName).toList();
    }

    @Transactional(readOnly = true)
    public DecisionReport decisions(int yearId, Integer gradeId, String className) {
        access.requireStaff("REPORT_VIEW");
        yearName(yearId);
        var students = decisionPupils(yearId, gradeId, className, null);
        record GroupKey(int grade,String className) {}
        var classes = new LinkedHashMap<GroupKey,List<DecisionPupil>>();
        var grades = new LinkedHashMap<Integer,List<DecisionPupil>>();
        for (var student : students) {
            classes.computeIfAbsent(new GroupKey(student.grade(), student.className()), key -> new ArrayList<>()).add(student);
            grades.computeIfAbsent(student.grade(), key -> new ArrayList<>()).add(student);
        }
        return new DecisionReport(classes.entrySet().stream().map(e -> new DecisionGroup(e.getKey().grade(),
                        e.getKey().className(), DecisionTotals.count(e.getValue()))).toList(),
                grades.entrySet().stream().map(e -> new DecisionGroup(e.getKey(), null, DecisionTotals.count(e.getValue()))).toList(),
                DecisionTotals.count(students), students);
    }

    private List<DecisionPupil> decisionPupils(int yearId, Integer gradeId, String className, Integer studentId) {
        return db.query("""
                SELECT st.id,st.name,g.grade,c.name,
                       JSON_VALUE(d.result,'$.learning'),JSON_VALUE(d.result,'$.conduct'),
                       JSON_VALUE(d.result,'$.award'),JSON_VALUE(d.result,'$.result'),
                       JSON_VALUE(d.result,'$.excused'),JSON_VALUE(d.result,'$.unexcused')
                FROM year_assessment_decision d JOIN class_term c ON c.id=d.class_term_id
                JOIN student st ON st.id=d.student_id
                JOIN grade g ON g.id=c.grade_id JOIN semester s ON s.id=c.semester_id
                WHERE s.school_year_id=? AND s.term=1 AND (? IS NULL OR g.id=?) AND (? IS NULL OR c.name=?)
                  AND (? IS NULL OR d.student_id=?)
                ORDER BY g.grade,c.name,st.name,st.id
                """, (rs,n) -> new DecisionPupil(rs.getInt(1), StudentCode.display(rs.getInt(1)), rs.getString(2),
                rs.getInt(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),
                rs.getObject(9,Integer.class),rs.getObject(10,Integer.class)),
                yearId, gradeId, gradeId, className, className, studentId, studentId);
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
        var released = new java.util.HashSet<Integer>();
        var now = LocalDateTime.now(SCHOOL_ZONE);
        for (var term : terms) {
            if (!term.roster().containsKey(studentId)) continue;
            var period = term.period();
            if ("PLANNED".equals(period.status())) continue;
            var deadline = workflow.semester(period.id(), false).gradeEntryDeadline();
            if ("CLOSED".equals(period.status()) || (deadline != null ? !now.isBefore(deadline)
                    : allNumericResultsReady(term, studentId))) released.add(period.id());
        }
        var conduct = released.contains(semesterId) ? db.query("""
                SELECT level,comment FROM student_conduct WHERE semester_id=? AND student_id=?
                """, (rs,n) -> new Conduct(rs.getString(1),rs.getString(2)),semesterId,studentId)
                .stream().findFirst().orElse(null) : null;
        var outcomes = new LinkedHashMap<String,Map<Integer,String>>();
        db.query("""
                SELECT ss.subject_id,s.term+1,a.outcome,s.id FROM student_subject_assessment a
                JOIN semester_subject ss ON ss.id=a.semester_subject_id JOIN semester s ON s.id=ss.semester_id
                WHERE s.school_year_id=? AND (? IS NULL OR s.id=?) AND a.student_id=?
                  AND ss.is_active=TRUE
                """, rs -> {
                    if (released.contains(rs.getInt(4))) outcomes.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>())
                            .put(rs.getInt(2),rs.getString(3));
                }, yearId, semesterId, semesterId, studentId);
        var subjectResults = subjectsOf(terms).stream().map(s -> {
            BigDecimal first = score(terms, 1, studentId, s.subjectId());
            BigDecimal second = score(terms, 2, studentId, s.subjectId());
            var ratings = outcomes.getOrDefault(s.subjectId(),Map.of());
            String firstOutcome = ratings.get(1);
            String secondOutcome = ratings.get(2);
            String annualOutcome = firstOutcome == null || secondOutcome == null ? null : secondOutcome;
            return new SubjectResult(s.subjectId(), s.subjectName(), first, second, annualAverage(first, second),
                    firstOutcome, secondOutcome, annualOutcome);
        }).toList();
        var decision = semesterId == null ? decisionPupils(yearId,null,null,studentId).stream().findFirst().orElse(null) : null;
        return new Slip(studentId, StudentCode.display(studentId), name, yearId, year, semesterId, slipTerms,
                subjectResults, decision, decision == null ? projectedLearning(subjectResults,
                semesterId == null ? 0 : slipTerms.get(0).term()) : null, conduct);
    }

    static boolean allNumericResultsReady(Term term, int studentId) {
        var numeric = term.subjects().stream().filter(s -> !s.qualitative()).toList();
        var scores = term.scores().getOrDefault(studentId, Map.of());
        return !numeric.isEmpty() && numeric.stream().allMatch(s -> scores.containsKey(s.subjectId()));
    }

    static String projectedLearning(List<SubjectResult> subjects, int term) {
        var scores = new ArrayList<BigDecimal>();
        var ratings = new ArrayList<String>();
        for (var subject : subjects) {
            String rating = switch (term) {
                case 1 -> subject.semester1Outcome();
                case 2 -> subject.semester2Outcome();
                default -> subject.annualOutcome();
            };
            BigDecimal score = switch (term) {
                case 1 -> subject.semester1();
                case 2 -> subject.semester2();
                default -> subject.annualAverage();
            };
            if ("EXEMPT".equals(rating) || (term == 0 && ("EXEMPT".equals(subject.semester1Outcome())
                    || "EXEMPT".equals(subject.semester2Outcome())))) return null;
            if ("PASS".equals(rating) || "FAIL".equals(rating)) ratings.add(rating);
            else if (score != null) scores.add(score);
            else return null;
        }
        return scores.size() < 6 ? null : YearAssessmentController.learning(scores,ratings).name();
    }

    private String yearName(int yearId) {
        return workflow.one("SELECT year FROM school_year WHERE id=?", (rs, i) -> rs.getString(1), yearId);
    }

    private List<Period> ownPeriods(int studentId) {
        LocalDateTime now = LocalDateTime.now(SCHOOL_ZONE);
        return db.query("""
                SELECT DISTINCT s.id,s.school_year_id,s.term,s.status FROM semester s JOIN class_term c ON c.semester_id=s.id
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
        return new Period(rs.getInt(1), rs.getInt(2), rs.getInt(3) + 1, rs.getString(4));
    }

    List<Term> loadTerms(int yearId, Integer semesterId, Integer studentId) {
        var periods = db.query("""
                SELECT id,school_year_id,term,status FROM semester WHERE school_year_id=? AND (? IS NULL OR id=?) ORDER BY term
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
                SELECT st.id,c.id room_id,g.id grade_id,g.grade,c.name,st.name
                FROM class_detail d JOIN student st ON st.id=d.student_id
                JOIN class_term c ON c.id=d.class_term_id JOIN grade g ON c.grade_id=g.id
                WHERE c.semester_id=? AND st.deleted_at IS NULL AND (? IS NULL OR st.id=?)
                  AND d.valid_from<=? AND (d.valid_to IS NULL OR d.valid_to>?)
                ORDER BY d.valid_from,d.id
                """, rs -> {
            roster.put(rs.getInt(1), new Placement(rs.getInt(2), new Classroom(rs.getInt(3), rs.getInt(4), rs.getString(5)), rs.getString(6)));
        }, semesterId, studentId, studentId, at, at);
        var subjectById = new LinkedHashMap<Integer, SubjectOption>();
        db.query("SELECT id,subject_id,subject_name,qualitative FROM semester_subject WHERE semester_id=? AND is_active=TRUE ORDER BY subject_name,id", rs -> {
            subjectById.put(rs.getInt(1), new SubjectOption(rs.getString(2), rs.getString(3), rs.getBoolean(4)));
        }, semesterId);
        var marks = new LinkedHashMap<GradeKey, List<Mark>>();
        if (!roster.isEmpty()) db.query("""
                SELECT DISTINCT ss.id,d.student_id,c.id room_id,ss.semester_subject_id,COALESCE(r.weight,ss.applied_weight),e.score,
                    ss.locked_at IS NOT NULL locked,ss.score_type_id,r.best_count,r.group_average
                FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                JOIN score_sheet ss ON ss.class_term_id=c.id
                LEFT JOIN class_grading_rule r ON r.class_term_id=c.id AND r.semester_subject_id=ss.semester_subject_id
                    AND r.score_type_id=ss.score_type_id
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
            if (placing != null && placing.roomId() == roomId && subjectById.containsKey(subjectId) && !subjectById.get(subjectId).qualitative()) {
                marks.computeIfAbsent(new GradeKey(pupilId, roomId, subjectId), ignored -> new ArrayList<>())
                        .add(new Mark(pupilId, subjectId, rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBoolean(7),
                                null,false,rs.getInt(8),rs.getInt(9),rs.getInt(1),rs.getBoolean(10)));
            }
        }, semesterId, studentId, studentId, at, at, at.toLocalDate());

        var scores = new LinkedHashMap<Integer, Map<String, BigDecimal>>();
        boolean entryClosed = AcademicWorkflow.entryClosed(semester);
        var missingSlots = AssessmentPlan.missing(db, semesterId, null, at.toLocalDate()).stream()
                .collect(java.util.stream.Collectors.groupingBy(AssessmentPlan.MissingSlot::classId,
                        java.util.stream.Collectors.mapping(AssessmentPlan.MissingSlot::subjectId, java.util.stream.Collectors.toSet())));
        marks.forEach((key, columns) -> {
            int subjectId = key.semesterSubjectId();
            if (missingSlots.getOrDefault(key.roomId(), Set.of()).contains(subjectId)) return;
            var score = AcademicReports.studentScore(List.of(new Subject(subjectId, BigDecimal.ONE)),
                    Map.of(subjectId, AcademicReports.counted(columns)), semester.scale(), true, entryClosed);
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
