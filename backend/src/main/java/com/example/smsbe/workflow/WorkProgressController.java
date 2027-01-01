package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


@RestController
@RequestMapping("/v1/workflow/progress")
class WorkProgressController {
    record Room(int id, String name, int grade, boolean hasHomeroom) {}
    record Subject(int id, String name, boolean qualitative) {}
    record Scope(int classId, int subjectId) {}
    enum Status { EMPTY, MISSING_COLUMNS, NOT_STARTED, INCOMPLETE, COMPLETE }
    record Board(int classId, String className, int grade, int subjectId, String subjectName, boolean qualitative,
                 List<String> teachers, int total, int complete, Status status, List<String> missingColumns) {}
    record Progress(int unassigned, int withoutHomeroom, List<Board> boards) {}

    private final JdbcTemplate db;
    private final Access access;
    private final AcademicWorkflow workflow;

    WorkProgressController(JdbcTemplate db, Access access, AcademicWorkflow workflow) {
        this.db = db;
        this.access = access;
        this.workflow = workflow;
    }

    @GetMapping
    @Transactional(readOnly = true)
    ResponseWrapper<Progress> progress(@RequestParam int semesterId) {
        var actor = access.requireStaff("REPORT_VIEW");
        if (!"ACADEMIC_STAFF".equals(actor.role()) || !actor.permissions().contains("SCHOOL_VIEW"))
            throw Access.forbidden();
        var semester = workflow.semester(semesterId, false);
        var at = AcademicReports.asOf(semester, java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
        var rooms = db.query("""
                SELECT c.id,c.name,g.grade,u.id IS NOT NULL AS has_homeroom
                FROM class_term c JOIN grade g ON g.id=c.grade_id
                LEFT JOIN app_user u ON u.id=c.homeroom_teacher_id AND u.is_active=TRUE
                WHERE c.semester_id=? ORDER BY g.grade,c.name
                """, (rs, i) -> new Room(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getBoolean(4)), semesterId);
        var subjects = db.query("""
                SELECT id,subject_name,qualitative FROM semester_subject WHERE semester_id=? AND is_active=TRUE
                ORDER BY subject_name,id
                """, (rs, i) -> new Subject(rs.getInt(1), rs.getString(2), rs.getBoolean(3)), semesterId);
        Map<Scope,List<String>> assignments = new HashMap<>();
        db.query("""
                SELECT a.class_term_id,a.semester_subject_id,u.display_name
                FROM teaching_assignment a JOIN app_user u ON u.id=a.teacher_user_id AND u.is_active=TRUE
                JOIN class_term c ON c.id=a.class_term_id
                WHERE c.semester_id=? AND a.is_active=TRUE ORDER BY u.display_name,u.id
                """, rs -> {
            var scope = new Scope(rs.getInt(1), rs.getInt(2));
            assignments.computeIfAbsent(scope, key -> new ArrayList<>()).add(rs.getString(3));
        }, semesterId);
        Map<Integer,Set<Integer>> assessed = new HashMap<>();
        db.query("""
                SELECT a.semester_subject_id,a.student_id
                FROM student_subject_assessment a JOIN semester_subject ss ON ss.id=a.semester_subject_id
                WHERE ss.semester_id=? AND ss.is_active=TRUE AND ss.qualitative=TRUE
                """, rs -> {
            assessed.computeIfAbsent(rs.getInt(1), key -> new HashSet<>()).add(rs.getInt(2));
        }, semesterId);
        int unassigned = Objects.requireNonNull(db.queryForObject("""
                SELECT COUNT(*) FROM student st WHERE st.deleted_at IS NULL AND st.status='ACTIVE'
                  AND st.admitted_on<=?
                  AND NOT EXISTS (
                      SELECT 1 FROM class_detail d JOIN class_term c ON c.id=d.class_term_id
                      WHERE d.student_id=st.id AND c.semester_id=?
                  )
                """, Integer.class, semester.ends(), semesterId));
        List<Board> boards = new ArrayList<>();
        for (var room : rooms) {
            var roster = AcademicReports.classMarks(db, semesterId, room.id(), at);
            for (var subject : subjects) {
                boards.add(board(room, subject, roster, assignments.getOrDefault(new Scope(room.id(), subject.id()), List.of()),
                        assessed.getOrDefault(subject.id(), Set.of())));
            }
        }
        return new ResponseWrapper<Progress>().setStatusCode(200)
                .setData(new Progress(unassigned, (int) rooms.stream().filter(room -> !room.hasHomeroom()).count(), boards));
    }

    private Board board(Room room, Subject subject, AcademicReports.ClassMarks roster, List<String> teachers, Set<Integer> assessed) {
        int completed = 0;
        boolean started = false;
        var uncreated = new java.util.LinkedHashSet<String>();
        for (int pupil : roster.names().keySet()) {
            if (subject.qualitative()) {
                if (assessed.contains(pupil)) { completed++; started = true; }
                continue;
            }
            if (roster.exemptions().getOrDefault(pupil, Set.of()).contains(subject.id())) {
                completed++;
                continue;
            }
            var marks = roster.marks().getOrDefault(pupil, Map.of()).getOrDefault(subject.id(), List.of());
            for (var mark : marks) {
                if (mark.uncreated()) uncreated.add(mark.label());
                if (mark.score() != null) started = true;
            }
            if (!marks.isEmpty() && marks.stream().allMatch(mark -> mark.score() != null)) completed++;
        }
        int total = roster.names().size();
        Status status = total == 0 ? Status.EMPTY
                : !uncreated.isEmpty() ? Status.MISSING_COLUMNS
                : completed == total ? Status.COMPLETE
                : started ? Status.INCOMPLETE : Status.NOT_STARTED;
        return new Board(room.id(), room.name(), room.grade(), subject.id(), subject.name(), subject.qualitative(),
                teachers, total, completed, status, List.copyOf(uncreated));
    }
}
