package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.access.Access.Actor;
import com.example.smsbe.core.StudentCode;
import com.example.smsbe.core.SchoolController;
import com.example.smsbe.workflow.AcademicWorkflow.Semester;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.stream.Collectors;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;
import static com.example.smsbe.workflow.AcademicWorkflow.conflict;

@Service
public class AcademicReports {
    public record Scope(int semesterId, Integer semesterSubjectId, Integer classTermId) { }
    public record ResultRow(int classTermId, String className, int total, int passed, BigDecimal rate, int missing, int exempt) { }
    public record StudentDetail(int studentId, String className, String studentCode, String name, BigDecimal score, boolean passed,
                                boolean missing, List<String> missingColumns, List<String> exemptSubjects) { }
    public record ReportDetails(BigDecimal threshold, List<StudentDetail> students) { }
    public record Summary(int semesterId, Integer semesterSubjectId, Integer classTermId, boolean ready,
                          LocalDateTime asOf, List<ResultRow> rows, List<Map<String,Object>> publications) { }
    public record Archive(int id, int semesterId, Integer semesterSubjectId, Integer classTermId,
                          LocalDateTime asOf, LocalDateTime publishedAt, Integer previousPublicationId,
                          List<ResultRow> rows, List<Map<String,Object>> changes) { }
    public record StudentResult(int id, String sourceCode, String name, String className, BigDecimal semester1, BigDecimal semester2) {
        @JsonProperty("studentCode")
        public String studentCode() { return StudentCode.display(id); }
    }
    public record StudentSearch(List<StudentResult> content, long totalItems) { }
    record Pupil(int id, String name, String sourceCode) { }
    record StudentRoom(int term, int roomId, String roomName, int semesterId) { }
    record Subject(int id, BigDecimal weight, String name) {
        Subject(int id, BigDecimal weight) { this(id,weight,null); }
    }
    record Room(int id, String name) { }
    record Mark(int studentId, int subjectId, BigDecimal weight, BigDecimal score, boolean locked, String label, boolean uncreated,
                int typeId, int bestCount, int sheetId, boolean groupAverage) {
        Mark(int studentId,int subjectId,BigDecimal weight,BigDecimal score,boolean locked,String label,boolean uncreated,
             int typeId,int bestCount,int sheetId) {
            this(studentId,subjectId,weight,score,locked,label,uncreated,typeId,bestCount,sheetId,false);
        }
        Mark(int studentId,int subjectId,BigDecimal weight,BigDecimal score,boolean locked,String label,boolean uncreated) {
            this(studentId,subjectId,weight,score,locked,label,uncreated,0,0,0);
        }
        Mark(int studentId,int subjectId,BigDecimal weight,BigDecimal score,boolean locked,String label) {
            this(studentId,subjectId,weight,score,locked,label,false);
        }
        Mark(int studentId,int subjectId,BigDecimal weight,BigDecimal score,boolean locked) {
            this(studentId,subjectId,weight,score,locked,null);
        }
    }
    record ClassMarks(Map<Integer,String> names, Map<Integer,Map<Integer,List<Mark>>> marks,
                      Map<Integer,Set<Integer>> exemptions) {
        List<Subject> applicable(int id,List<Subject> subjects) {
            var waived=exemptions.get(id);
            return waived==null ? subjects : subjects.stream().filter(s -> !waived.contains(s.id())).toList();
        }
    }
    public record SubjectRows(int subjectId,String name,List<ResultRow> rows) {}
    public record Overview(LocalDateTime asOf,List<SubjectRows> subjects) {}
    record StudentScore(BigDecimal score, boolean missing, boolean finalized) { }
    record ClassReport(ResultRow row, boolean finalized, boolean missingRequiredColumns) { }
    record Weighted(BigDecimal value, BigDecimal weight) { }
    record Prior(int id, LocalDateTime publishedAt) { }

    private static final MathContext PRECISION=MathContext.DECIMAL128;
    private static final String SAME_SCOPE="semester_id=? AND semester_subject_id <=> ? AND class_term_id <=> ?";
    private static final String STUDENT_SEARCH_FROM="""
            FROM student st WHERE st.deleted_at IS NULL
            AND (CAST(st.id AS CHAR)=? OR st.source_code=? OR st.id=?
                 OR st.name LIKE ? ESCAPE '!' OR st.email LIKE ? ESCAPE '!' OR EXISTS (
                SELECT 1 FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                JOIN semester s ON s.id=c.semester_id
                WHERE d.student_id=st.id AND s.school_year_id=? AND c.name LIKE ? ESCAPE '!'))
            AND (EXISTS (SELECT 1 FROM semester s WHERE s.school_year_id=? AND st.admitted_on BETWEEN s.start_date AND s.end_date)
              OR EXISTS (SELECT 1 FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                  JOIN semester s ON s.id=c.semester_id WHERE d.student_id=st.id AND s.school_year_id=?))
            """;
    private final JdbcTemplate db;
    private final Access access;
    private final AcademicWorkflow workflow;
    private final ObjectMapper json;

    public AcademicReports(JdbcTemplate db, Access access, AcademicWorkflow workflow, ObjectMapper json) {
        this.db=db;
        this.access=access;
        this.workflow=workflow;
        this.json=json;
    }

    @Transactional(readOnly=true)
    public Summary preview(Scope scope) {
        can("REPORT_VIEW");
        return calculate(scope,workflow.semester(scope.semesterId(),false),now(),true);
    }

    @Transactional(readOnly=true)
    public StudentSearch students(int yearId, String keyword, int page, int size) {
        access.requireStaff("STUDENT_VIEW");
        if (yearId < 1 || page < 0 || size < 1 || size > 50 || keyword.length() > 255) throw bad("Thông tin tra cứu không hợp lệ.");
        String term=keyword.trim();
        Integer generatedId=StudentCode.generatedId(term);
        String legacyCode=generatedId==null?term:null;
        String pattern=generatedId==null?"%"+term.replace("!","!!").replace("%","!%").replace("_","!_")+"%":null;
        var pupils=db.query("SELECT st.id,st.name,st.source_code "+STUDENT_SEARCH_FROM+" ORDER BY st.name,st.id LIMIT ? OFFSET ?",
                (rs,row)->new Pupil(rs.getInt(1),rs.getString(2),rs.getString(3)),legacyCode,legacyCode,generatedId,pattern,pattern,yearId,pattern,yearId,yearId,size,(long)page*size);
        long count=db.queryForObject("SELECT COUNT(*) "+STUDENT_SEARCH_FROM,Long.class,legacyCode,legacyCode,generatedId,pattern,pattern,yearId,pattern,yearId,yearId);
        List<StudentResult> rows=new ArrayList<>();
        Map<Integer, Map<Integer, BigDecimal>> roomScores=new LinkedHashMap<>();
        LocalDateTime at=now();
        for (Pupil pupil:pupils) {
            var rooms=db.query("""
                    SELECT s.term,c.id,c.name,s.id FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                    JOIN semester s ON s.id=c.semester_id WHERE d.student_id=? AND s.school_year_id=? ORDER BY s.term
                    """,(rs,row)->new StudentRoom(rs.getInt(1),rs.getInt(2),rs.getString(3),rs.getInt(4)),pupil.id(),yearId);
            String roomName=null;
            BigDecimal first=null;
            BigDecimal second=null;
            for (StudentRoom room:rooms) {
                roomName=room.roomName();
                var results=roomScores.computeIfAbsent(room.roomId(),ignored->{
                    Semester semester=workflow.semester(room.semesterId(),false);
                    return finalizedScores(db,room.roomId(),subjects(room.semesterId(),null),semester,asOf(semester,at));
                });
                if (room.term()==0) first=results.get(pupil.id());
                else second=results.get(pupil.id());
            }
            rows.add(new StudentResult(pupil.id(),pupil.sourceCode(),pupil.name(),roomName,first,second));
        }
        return new StudentSearch(rows,count);
    }

    @Transactional(readOnly=true)
    public Overview overview(int semesterId, Integer roomId) {
        can("REPORT_VIEW");
        Semester semester=workflow.semester(semesterId,false);
        var at=asOf(semester,now());
        var rooms=rooms(semesterId,roomId);
        var subjects=subjects(semesterId,null);
        var groups=subjects.stream().map(s -> new SubjectRows(s.id(),s.name(),new ArrayList<>())).toList();
        boolean ended=AcademicWorkflow.entryClosed(semester);
        for (Room room:rooms) {
            var roster=classMarks(db,semester.id(),room.id(),at);
            for (int i=0;i<subjects.size();i++) {
                groups.get(i).rows().add(summarize(room,List.of(subjects.get(i)),semester,roster,true,ended).row());
            }
        }
        return new Overview(at,groups);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int publish(Scope scope) {
        Actor actor=can("REPORT_PUBLISH");
        Semester semester=workflow.semester(scope.semesterId(),true);
        if ("PLANNED".equals(semester.status())) throw conflict("Chỉ phát hành báo cáo của học kỳ đã mở.");
        LocalDateTime time=now();
        Summary draft=calculate(scope,semester,time,false);
        if (!draft.ready()) throw conflict("Cần có sĩ số, môn áp dụng, đủ cột theo kế hoạch và kết thúc nhập điểm trước khi phát hành.");
        Prior previous=db.query("SELECT id,published_at FROM report_publication WHERE "+SAME_SCOPE+" ORDER BY id DESC LIMIT 1",
                (rs,i)->new Prior(rs.getInt(1),rs.getObject(2,LocalDateTime.class)),scope.semesterId(),scope.semesterSubjectId(),scope.classTermId())
                .stream().findFirst().orElse(null);
        int publication=workflow.insert("""
                INSERT INTO report_publication(semester_id,class_term_id,semester_subject_id,previous_publication_id,
                    published_by_user_id,as_of_at,published_at,result_payload) VALUES(?,?,?,?,?,?,?,?)
                """,scope.semesterId(),scope.classTermId(),scope.semesterSubjectId(),previous==null?null:previous.id(),
                actor.id(),draft.asOf(),time,serialize(draft.rows()));
        if(previous!=null) linkChanges(publication,previous.publishedAt(),time,scope,draft.asOf());
        return publication;
    }

    @Transactional(readOnly=true)
    public Archive archive(int id) {
        can("REPORT_VIEW");
        return workflow.one("""
                SELECT id,semester_id,semester_subject_id,class_term_id,as_of_at,published_at,previous_publication_id,result_payload
                FROM report_publication WHERE id=?
                """,(rs,i)->new Archive(rs.getInt(1),rs.getInt(2),rs.getObject(3,Integer.class),rs.getObject(4,Integer.class),
                        rs.getObject(5,LocalDateTime.class),rs.getObject(6,LocalDateTime.class),rs.getObject(7,Integer.class),
                        deserialize(rs.getString(8)),changes(id)),id);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public ReportDetails details(int semesterId, Integer subjectId, Integer classTermId, Integer grade) {
        can("REPORT_VIEW");
        Semester semester=workflow.semester(semesterId,false);
        var rooms=db.query("""
                SELECT c.id,c.name FROM class_term c JOIN grade g ON g.id=c.grade_id
                WHERE c.semester_id=? AND (? IS NULL OR c.id=?) AND (? IS NULL OR g.grade=?)
                ORDER BY c.name
                """,(rs,i)->new Room(rs.getInt(1),rs.getString(2)),semesterId,classTermId,classTermId,grade,grade);
        if (rooms.isEmpty()) throw bad("Không tìm thấy lớp phù hợp trong học kỳ được chọn.");
        List<Subject> subjects=subjects(semesterId,subjectId);
        if (subjectId!=null && subjects.isEmpty()) throw bad("Môn học không được áp dụng trong học kỳ này.");
        boolean bySubject=subjectId!=null;
        BigDecimal threshold=bySubject?semester.passSubject():semester.passTerm();
        LocalDateTime at=asOf(semester,now());
        boolean ended=AcademicWorkflow.entryClosed(semester);
        List<StudentDetail> students=new ArrayList<>();
        for (Room selected:rooms) {
            ClassMarks room=classMarks(db,semester.id(),selected.id(),at);
            room.names().forEach((id,name)->{
                var marks=room.marks().getOrDefault(id,Map.of());
                var applicable=room.applicable(id,subjects);
                StudentScore result=scoreApplicable(subjects,applicable,marks,semester.scale(),bySubject,ended);
                students.add(detail(id,selected.name(),name,result,threshold,applicable,marks,
                        subjects.stream().filter(s -> !applicable.contains(s)).map(Subject::name).toList()));
            });
        }
        return new ReportDetails(threshold,students);
    }

    public record RuleChange(int semesterId, BigDecimal subjectPassScore, BigDecimal termPassScore,
                             int scoreScale, int maxClassSize, int minAge, int maxAge) {}
    public record Comparison(String label, int before, int after, int changed) {}
    public record RuleImpact(int total, List<Comparison> results, List<String> overCapacity, int outsideAge) {}

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public RuleImpact previewRules(RuleChange change) {
        can("SCHOOL_WRITE");
        can("REPORT_VIEW");
        if (!SchoolController.validScore(change.subjectPassScore()) || !SchoolController.validScore(change.termPassScore())
                || change.scoreScale()<0 || change.scoreScale()>2 || change.maxClassSize()<1
                || change.minAge()<0 || change.maxAge()>120 || change.minAge()>change.maxAge())
            throw bad("Kiểm tra lại ngưỡng đạt, số chữ số thập phân, sĩ số và độ tuổi.");
        Semester semester=workflow.semester(change.semesterId(),false);
        var rooms=db.query("SELECT id,name FROM class_term WHERE semester_id=? ORDER BY name",
                (rs,i)->new Room(rs.getInt(1),rs.getString(2)),semester.id());
        var subjects=subjects(semester.id(),null);
        var at=asOf(semester,now());
        boolean ended=AcademicWorkflow.entryClosed(semester);
        // Read each roster once. Both sides use the same marks, dates and BM5 rounding rules.
        var counts=new ArrayList<ImpactCounter>();
        counts.add(new ImpactCounter("Cả học kỳ",subjects,false));
        for (Subject subject:subjects) counts.add(new ImpactCounter(subject.name(),List.of(subject),true));
        int total=0;
        for (Room room:rooms) {
            var roster=classMarks(db,semester.id(),room.id(),at);
            total+=roster.names().size();
            for (Integer id:roster.names().keySet()) {
                var marks=roster.marks().getOrDefault(id,Map.of());
                for (var counter:counts) counter.compare(marks,semester,change,ended,roster.applicable(id,counter.subjects));
            }
        }
        var overCapacity=db.query("""
                SELECT c.name,COUNT(*) FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                WHERE c.semester_id=? AND d.valid_to IS NULL GROUP BY c.id,c.name HAVING COUNT(*)>? ORDER BY c.name
                """,(rs,i)->rs.getString(1)+" ("+rs.getInt(2)+")",semester.id(),change.maxClassSize());
        int outsideAge=db.queryForObject("""
                SELECT COUNT(*) FROM student WHERE deleted_at IS NULL AND admitted_on BETWEEN ? AND ?
                AND TIMESTAMPDIFF(YEAR,dob,admitted_on) NOT BETWEEN ? AND ?
                """,Integer.class,semester.starts(),semester.ends(),change.minAge(),change.maxAge());
        return new RuleImpact(total,counts.stream().map(ImpactCounter::result).toList(),overCapacity,outsideAge);
    }

    static final class ImpactCounter {
        final String label;
        final List<Subject> subjects;
        final boolean bySubject;
        int before, after, changed;

        ImpactCounter(String label,List<Subject> subjects,boolean bySubject) {
            this.label=label;
            this.subjects=subjects;
            this.bySubject=bySubject;
        }

        void compare(Map<Integer,List<Mark>> marks,Semester semester,RuleChange change,boolean ended) {
            compare(marks,semester,change,ended,subjects);
        }

        void compare(Map<Integer,List<Mark>> marks,Semester semester,RuleChange change,boolean ended,List<Subject> applicable) {
            if (applicable.isEmpty()) return;
            var current=studentScore(applicable,marks,semester.scale(),bySubject,ended);
            var proposed=semester.scale()==change.scoreScale()?current:
                    studentScore(applicable,marks,change.scoreScale(),bySubject,ended);
            boolean was=passes(current,bySubject?semester.passSubject():semester.passTerm(),subjects);
            boolean will=passes(proposed,bySubject?change.subjectPassScore():change.termPassScore(),subjects);
            if (was) before++;
            if (will) after++;
            if (was!=will) changed++;
        }

        Comparison result() { return new Comparison(label,before,after,changed); }
    }

    private static boolean passes(StudentScore result, BigDecimal threshold, List<Subject> subjects) {
        return !subjects.isEmpty() && result.score()!=null && result.score().compareTo(threshold)>=0;
    }

    static StudentDetail detail(int id, String className, String name, StudentScore result, BigDecimal threshold,
                                List<Subject> subjects, Map<Integer,List<Mark>> marks, List<String> exemptSubjects) {
        List<String> gaps=new ArrayList<>();
        if (subjects.isEmpty() && exemptSubjects.isEmpty()) gaps.add("Chưa có môn tính điểm");
        for (Subject subject:subjects) {
            List<Mark> columns=marks.getOrDefault(subject.id(),List.of());
            if (columns.isEmpty()) gaps.add(subject.name()+" — chưa có cột áp dụng");
            for (Mark column:columns) {
                if (column.score()==null) gaps.add(subject.name()+" — "+column.label());
            }
        }
        return new StudentDetail(id,className,StudentCode.display(id),name,result.score(),passes(result,threshold,subjects),
                result.missing(),List.copyOf(gaps),exemptSubjects);
    }

    private List<Room> rooms(int semesterId, Integer roomId) {
        var rooms=db.query("SELECT id,name FROM class_term WHERE semester_id=? AND (? IS NULL OR id=?) ORDER BY name",
                (rs,i)->new Room(rs.getInt(1),rs.getString(2)),semesterId,roomId,roomId);
        if (roomId!=null && rooms.isEmpty()) throw bad("Lớp không thuộc học kỳ được chọn.");
        return rooms;
    }

    private Summary calculate(Scope scope, Semester semester, LocalDateTime now, boolean listVersions) {
        LocalDateTime asOf=asOf(semester,now);
        var rooms=rooms(scope.semesterId(),scope.classTermId());
        List<Subject> subjects=subjects(scope.semesterId(),scope.semesterSubjectId());
        if (scope.semesterSubjectId()!=null && subjects.isEmpty()) throw bad("Môn học không được áp dụng trong học kỳ này.");
        boolean bySubject=scope.semesterSubjectId()!=null;
        boolean entryClosed=AcademicWorkflow.entryClosed(semester);
        List<ClassReport> reports=rooms.stream().map(room->summarize(room,subjects,semester,classMarks(db,semester.id(),room.id(),asOf),bySubject,entryClosed)).toList();
        List<ResultRow> rows=reports.stream().map(ClassReport::row).toList();
        boolean ready=!"PLANNED".equals(semester.status()) && !subjects.isEmpty() && rows.stream().anyMatch(row->row.total()>row.exempt())
                && rows.stream().noneMatch(row -> row.missing()>0)
                && reports.stream().noneMatch(ClassReport::missingRequiredColumns)
                && (entryClosed || (semester.gradeEntryDeadline()==null && reports.stream().allMatch(ClassReport::finalized)));
        return new Summary(scope.semesterId(),scope.semesterSubjectId(),scope.classTermId(),ready,asOf,rows,
                listVersions?publications(scope):List.of());
    }

    static ClassReport summarize(Room room, List<Subject> subjects, Semester semester, ClassMarks roster, boolean bySubject, boolean entryClosed) {
        var results=scoresByStudent(roster,subjects,semester.scale(),bySubject,entryClosed);
        int exempt=0;
        BigDecimal pass=bySubject?semester.passSubject():semester.passTerm();
        int passed=0;
        int missing=0;
        for (StudentScore result:results.values()) {
            if (result.score()==null && !result.missing()) exempt++;
            if (result.missing()) missing++;
            if (passes(result,pass,subjects)) passed++;
        }
        int eligible=results.size()-exempt-missing;
        BigDecimal rate=eligible==0?null:BigDecimal.valueOf(passed*100L).divide(BigDecimal.valueOf(eligible),2,RoundingMode.HALF_UP);
        return new ClassReport(new ResultRow(room.id(),room.name(),results.size(),passed,rate,missing,exempt),
                results.values().stream().allMatch(StudentScore::finalized),
                roster.names().keySet().stream().anyMatch(id -> roster.applicable(id, subjects).stream().anyMatch(subject ->
                        roster.marks().getOrDefault(id, Map.of()).getOrDefault(subject.id(), List.of()).stream().anyMatch(Mark::uncreated))));
    }

    private static Map<Integer,BigDecimal> finalizedScores(JdbcTemplate db, int roomId, List<Subject> subjects,
                                                           Semester semester, LocalDateTime asOf) {
        Map<Integer,BigDecimal> finalized=new LinkedHashMap<>();
        scoresByStudent(classMarks(db,semester.id(),roomId,asOf),subjects,semester.scale(),subjects.size()==1,AcademicWorkflow.entryClosed(semester)).forEach((id,result)->
                finalized.put(id,result.finalized() && !result.missing() ? result.score() : null));
        return finalized;
    }

    record Standing(BigDecimal average, int rank, int total) {}

    static Map<Integer,Standing> standings(JdbcTemplate db, AcademicWorkflow.Semester semester, ClassMarks published) {
        var subjects = db.query("""
                SELECT id,weight FROM semester_subject WHERE semester_id=? AND is_active=TRUE AND qualitative=FALSE
                """,(rs,i) -> new Subject(rs.getInt(1),rs.getBigDecimal(2)),semester.id());
        return rank(scoresByStudent(published,subjects,semester.scale(),false,AcademicWorkflow.entryClosed(semester)));
    }

    static Map<Integer,Standing> rank(Map<Integer,StudentScore> scores) {
        var sorted = scores.entrySet().stream()
                .filter(e -> e.getValue().finalized() && !e.getValue().missing() && e.getValue().score()!=null)
                .sorted((a,b) -> b.getValue().score().compareTo(a.getValue().score())).toList();
        var standings = new LinkedHashMap<Integer,Standing>();
        BigDecimal previous = null;
        int position = 0;
        for (var entry : sorted) {
            BigDecimal score = entry.getValue().score();
            if (previous==null || score.compareTo(previous)!=0) position = standings.size()+1;
            standings.put(entry.getKey(),new Standing(score,position,sorted.size()));
            previous = score;
        }
        return standings;
    }

    private static Map<Integer,StudentScore> scoresByStudent(ClassMarks room, List<Subject> subjects,
                                                            int scale, boolean bySubject, boolean entryClosed) {
        Map<Integer,StudentScore> results=new LinkedHashMap<>();
        for (int id:room.names().keySet()) {
            results.put(id,scoreApplicable(subjects,room.applicable(id,subjects),room.marks().getOrDefault(id,Map.of()),scale,bySubject,entryClosed));
        }
        return results;
    }

    private static StudentScore scoreApplicable(List<Subject> subjects,List<Subject> applicable,
                                                Map<Integer,List<Mark>> marks,int scale,boolean bySubject,boolean ended) {
        // Null marks an entirely waived scope, distinct from an incomplete scope.
        if (!subjects.isEmpty() && applicable.isEmpty()) return new StudentScore(null,false,true);
        return studentScore(applicable,marks,scale,bySubject,ended);
    }

    static ClassMarks classMarks(JdbcTemplate db, int semesterId, int roomId, LocalDateTime asOf) {
        return classMarks(db, semesterId, roomId, asOf, false);
    }

    static ClassMarks classMarks(JdbcTemplate db, int semesterId, int roomId, LocalDateTime asOf, boolean publishedOnly) {
        Map<Integer,String> roster=new LinkedHashMap<>();
        Map<Integer,Set<Integer>> exemptions=new LinkedHashMap<>();
        db.query("""
                SELECT DISTINCT cd.student_id,st.name,waived.semester_subject_id
                FROM class_detail cd JOIN student st ON st.id=cd.student_id
                JOIN class_term c ON c.id=cd.class_term_id
                LEFT JOIN (student_subject_assessment waived JOIN semester_subject sub ON sub.id=waived.semester_subject_id)
                    ON waived.student_id=cd.student_id AND waived.outcome='EXEMPT' AND sub.semester_id=c.semester_id
                WHERE cd.class_term_id=? AND cd.valid_from<=? AND (cd.valid_to IS NULL OR cd.valid_to>?) AND st.deleted_at IS NULL
                ORDER BY cd.student_id
                """,rs->{
                    int id=rs.getInt(1);
                    roster.put(id,rs.getString(2));
                    int subject=rs.getInt(3);
                    if (!rs.wasNull()) exemptions.computeIfAbsent(id,k -> new HashSet<>()).add(subject);
                },roomId,asOf,asOf);
        if (roster.isEmpty()) return new ClassMarks(roster,Map.of(),exemptions);

        List<Mark> scores=db.query("""
                SELECT cd.student_id,ss.semester_subject_id,COALESCE(r.weight,ss.applied_weight),e.score,ss.locked_at IS NOT NULL,
                    ss.applied_type_name,ss.column_no,ss.score_type_id,r.best_count,ss.id,r.group_average
                FROM class_detail cd JOIN score_sheet ss ON ss.class_term_id=cd.class_term_id
                LEFT JOIN class_grading_rule r ON r.class_term_id=ss.class_term_id AND r.semester_subject_id=ss.semester_subject_id
                    AND r.score_type_id=ss.score_type_id
                LEFT JOIN score_entry e ON e.score_sheet_id=ss.id AND e.student_id=cd.student_id AND (NOT ? OR ss.locked_at IS NOT NULL)
                WHERE cd.class_term_id=? AND cd.valid_from<=? AND (cd.valid_to IS NULL OR cd.valid_to>?)
                    AND ss.assessed_on<=? AND cd.valid_from<DATE_ADD(ss.assessed_on, INTERVAL 1 DAY)
                    AND (cd.valid_to IS NULL OR cd.valid_to>ss.assessed_on)
                    ORDER BY ss.score_type_id,ss.column_no
                """,(rs,i)->new Mark(rs.getInt(1),rs.getInt(2),rs.getBigDecimal(3),rs.getBigDecimal(4),rs.getBoolean(5),
                    rs.getString(6)+" "+rs.getInt(7),false,rs.getInt(8),rs.getInt(9),rs.getInt(10),rs.getBoolean(11)),
                publishedOnly,roomId,asOf,asOf,asOf.toLocalDate());
        var byStudent=scores.stream().collect(Collectors.groupingBy(Mark::studentId,Collectors.groupingBy(Mark::subjectId)));
        for (var slot : AssessmentPlan.missing(db, semesterId, roomId, asOf.toLocalDate())) {
            for (int pupil : roster.keySet()) {
                byStudent.computeIfAbsent(pupil, key -> new LinkedHashMap<>())
                        .computeIfAbsent(slot.subjectId(), key -> new ArrayList<>())
                        .add(new Mark(pupil, slot.subjectId(), slot.weight(), null, false, slot.label(), true));
            }
        }
        byStudent.values().forEach(subjects -> subjects.replaceAll((id, marks) -> counted(marks)));
        return new ClassMarks(roster,byStudent,exemptions);
    }

    // Rank independently for each student, subject and assessment type. Never overwrite attempts.
    static List<Mark> counted(List<Mark> marks) {
        if (marks.stream().noneMatch(m -> m.bestCount()>0)) return marks;
        var groups = marks.stream().collect(Collectors.groupingBy(Mark::typeId, LinkedHashMap::new, Collectors.toList()));
        var result = new ArrayList<Mark>();
        for (var group : groups.values()) {
            var first = group.get(0);
            int n = first.bestCount();
            if (n == 0) {
                result.addAll(group);
                continue;
            }
            group.sort(java.util.Comparator.comparing(Mark::score, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                    .thenComparing(Mark::locked, java.util.Comparator.reverseOrder()).thenComparingInt(Mark::sheetId));
            result.addAll(group.subList(0, Math.min(n, group.size())));
            if (group.size()<n) result.add(new Mark(first.studentId(),first.subjectId(),first.weight(),null,false,
                    first.label()+" (cần đủ "+n+" điểm)"));
        }
        return result;
    }

    static StudentScore studentScore(List<Subject> subjects, Map<Integer,List<Mark>> marks,
                                     int scale, boolean bySubject, boolean entryEnded) {
        List<Weighted> averages=new ArrayList<>();
        if (subjects.isEmpty()) return new StudentScore(null,true,false);
        boolean finalized=true;
        for (Subject subject:subjects) {
            List<Mark> columns=marks.getOrDefault(subject.id(),List.of());
            if (columns.isEmpty() || columns.stream().anyMatch(mark->mark.score()==null)) return new StudentScore(null,true,false);
            finalized &= columns.stream().allMatch(mark -> !mark.uncreated() && (entryEnded || mark.locked()));
            averages.add(new Weighted(subjectAverage(columns),subject.weight()));
        }
        BigDecimal value=bySubject?averages.get(0).value():weighted(averages);
        return new StudentScore(value.setScale(scale,RoundingMode.HALF_UP),false,finalized);
    }


    private List<Subject> subjects(int semesterId, Integer subjectId) {
        return db.query("SELECT id,weight,subject_name FROM semester_subject WHERE semester_id=? AND is_active=TRUE AND qualitative=FALSE AND (? IS NULL OR id=?) ORDER BY subject_name",
                (rs,i)->new Subject(rs.getInt(1),rs.getBigDecimal(2),rs.getString(3)),semesterId,subjectId,subjectId);
    }

    static LocalDateTime asOf(Semester semester, LocalDateTime now) {
        LocalDateTime end=semester.ends().plusDays(1).atStartOfDay().minus(1,ChronoUnit.MICROS);
        return now.isBefore(end)?now:end;
    }

    static BigDecimal subjectAverage(List<Mark> marks) {
        if (marks.isEmpty() || marks.stream().anyMatch(mark -> mark.score()==null)) return null;
        // Top N has already been selected per pupil. Keep individual attempts visible.
        var values = new ArrayList<Weighted>();
        var groups = new LinkedHashMap<Integer,List<Mark>>();
        for (var mark : marks) {
            if (mark.groupAverage()) groups.computeIfAbsent(mark.typeId(), k -> new ArrayList<>()).add(mark);
            else values.add(new Weighted(mark.score(),mark.weight()));
        }
        for (var group : groups.values()) {
            var sum = group.stream().map(Mark::score).reduce(BigDecimal.ZERO,BigDecimal::add);
            values.add(new Weighted(sum.divide(BigDecimal.valueOf(group.size()),PRECISION),group.get(0).weight()));
        }
        return weighted(values);
    }

    private static BigDecimal weighted(List<Weighted> marks) {
        BigDecimal total=BigDecimal.ZERO;
        BigDecimal divisor=BigDecimal.ZERO;
        for(Weighted mark:marks) {
            total=total.add(mark.value().multiply(mark.weight()));
            divisor=divisor.add(mark.weight());
        }
        return total.divide(divisor,PRECISION);
    }

    private void linkChanges(int publication, LocalDateTime since, LocalDateTime until, Scope scope, LocalDateTime asOf) {
        db.update("""
                INSERT INTO report_publication_change(publication_id,score_change_history_id)
                SELECT ?,h.id FROM score_change_history h JOIN score_change_request q ON q.id=h.request_id
                JOIN score_sheet ss ON ss.id=q.score_sheet_id JOIN class_term c ON c.id=ss.class_term_id
                WHERE c.semester_id=? AND (? IS NULL OR ss.class_term_id=?) AND (? IS NULL OR ss.semester_subject_id=?)
                    AND h.applied_at>? AND h.applied_at<=? AND ss.assessed_on<=?
                    AND EXISTS (SELECT 1 FROM class_detail cd WHERE cd.class_term_id=ss.class_term_id AND cd.student_id=q.student_id
                        AND cd.valid_from<=? AND (cd.valid_to IS NULL OR cd.valid_to>?))
                """,publication,scope.semesterId(),scope.classTermId(),scope.classTermId(),scope.semesterSubjectId(),
                scope.semesterSubjectId(),since,until,asOf.toLocalDate(),asOf,asOf);
    }

    private List<Map<String,Object>> publications(Scope scope) {
        var versions=db.queryForList("SELECT id,published_at publishedAt,previous_publication_id previousPublicationId FROM report_publication WHERE "
                +SAME_SCOPE+" ORDER BY id DESC",scope.semesterId(),scope.semesterSubjectId(),scope.classTermId());
        for(var row:versions) row.put("changes",changes(((Number)row.get("id")).intValue()));
        return versions;
    }

    private List<Map<String,Object>> changes(int publication) {
        return db.queryForList("""
                SELECT h.request_id requestId,h.old_score oldScore,h.new_score newScore FROM report_publication_change pc
                JOIN score_change_history h ON h.id=pc.score_change_history_id WHERE pc.publication_id=? ORDER BY h.id
                """,publication);
    }

    private Actor can(String permission) {
        return access.requireStaff(permission);
    }

    private String serialize(List<ResultRow> rows) {
        try {return json.writeValueAsString(rows);}
        catch(JsonProcessingException e) {throw new IllegalStateException("Không thể lưu bản phát hành báo cáo.",e);}
    }

    private List<ResultRow> deserialize(String rows) {
        try {return json.readValue(rows,new TypeReference<>(){ });}
        catch(JsonProcessingException e) {throw new IllegalStateException("Không thể đọc bản phát hành báo cáo.",e);}
    }

    private static LocalDateTime now() { return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS); }
}
