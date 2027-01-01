package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import static com.example.smsbe.workflow.AcademicWorkflow.*;

@RestController
@RequestMapping("/v1/workflow/feedback")
public class ScoreFeedbackController {
    private final Access access;
    private final JdbcTemplate db;

    public ScoreFeedbackController(Access access, JdbcTemplate db) {
        this.access=access;
        this.db=db;
    }

    record Message(String text) {}

    private static String body(Message message) {
        String text=message.text()==null ? "" : message.text().strip();
        if (text.isEmpty() || text.length()>500) throw bad("Nhập nội dung từ 1 đến 500 ký tự.");
        return text;
    }

    private int student() {
        var actor=access.require("SELF_VIEW");
        if (!Access.STUDENT.equals(actor.role()) || actor.studentId()==null) throw Access.forbidden();
        return actor.studentId();
    }

    private int teacher() {
        var actor=access.require("GRADE_REQUEST");
        if (!Access.TEACHER.equals(actor.role())) throw Access.forbidden();
        return actor.id();
    }

    private static final String ASSIGNED = """
            EXISTS (SELECT 1 FROM teaching_assignment a WHERE a.class_term_id=b.class_term_id
                AND a.semester_subject_id=b.semester_subject_id AND a.is_active=TRUE AND a.teacher_user_id=?)
            """;

    @GetMapping
    public ResponseWrapper<?> list() {
        boolean self=Access.STUDENT.equals(access.current().role());
        var rows=db.queryForList("""
                SELECT f.id,f.score_sheet_id sheetId,f.question,f.reply,f.submitted_at submittedAt,f.answered_at answeredAt,
                    f.original_score score,st.name,st.id studentId,c.name className,m.subject_name subject,
                    b.applied_type_name typeName,b.column_no columnNo,y.year,s.term+1 term,u.display_name teacherName,
                    c.id classTermId,m.id semesterSubjectId
                FROM student_score_feedback f JOIN student st ON st.id=f.student_id
                JOIN score_sheet b ON b.id=f.score_sheet_id JOIN class_term c ON c.id=b.class_term_id
                JOIN semester_subject m ON m.id=b.semester_subject_id JOIN semester s ON s.id=c.semester_id
                JOIN school_year y ON y.id=s.school_year_id LEFT JOIN app_user u ON u.id=f.answered_by
                WHERE
                """ + (self ? "f.student_id=?" : ASSIGNED) + " ORDER BY f.answered_at IS NULL DESC,f.id DESC",
                self ? student() : teacher());
        return ok(rows);
    }

    @PostMapping("/sheets/{id}")
    @Transactional
    public ResponseWrapper<?> ask(@PathVariable int id,@RequestBody Message question) {
        int student=student();
        try {
            int added=db.update("""
                    INSERT INTO student_score_feedback(student_id,score_sheet_id,original_score,question)
                    SELECT e.student_id,b.id,e.score,? FROM score_entry e JOIN score_sheet b ON b.id=e.score_sheet_id
                    JOIN semester_subject m ON m.id=b.semester_subject_id JOIN semester s ON s.id=m.semester_id
                    WHERE b.id=? AND e.student_id=? AND m.is_active AND s.status<>'PLANNED'
                      AND b.assessed_on<=DATE(TIMESTAMPADD(HOUR,7,UTC_TIMESTAMP()))
                      AND (b.locked_at IS NOT NULL OR s.status='CLOSED' OR s.grade_entry_deadline<=TIMESTAMPADD(HOUR,7,UTC_TIMESTAMP()))
                      AND EXISTS (SELECT 1 FROM class_detail d WHERE d.student_id=e.student_id AND d.class_term_id=b.class_term_id
                        AND d.valid_from<DATE_ADD(b.assessed_on,INTERVAL 1 DAY) AND (d.valid_to IS NULL OR d.valid_to>b.assessed_on))
                      AND EXISTS (SELECT 1 FROM teaching_assignment a WHERE a.class_term_id=b.class_term_id
                        AND a.semester_subject_id=b.semester_subject_id AND a.is_active)
                    """,body(question),id,student);
            if (added!=1) throw bad("Chỉ gửi yêu cầu cho điểm cá nhân đã công bố và có giáo viên phụ trách.");
        } catch (DuplicateKeyException e) {
            throw conflict("Điểm này đã có yêu cầu đang chờ phản hồi.");
        }
        return ok(Map.of("sent",true));
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseWrapper<?> answer(@PathVariable int id,@RequestBody Message reply) {
        int teacher=teacher();
        int count=db.update("""
                UPDATE student_score_feedback f JOIN score_sheet b ON b.id=f.score_sheet_id
                SET f.reply=?,f.answered_by=?,f.answered_at=CURRENT_TIMESTAMP
                WHERE f.id=? AND f.answered_at IS NULL AND
                """ + ASSIGNED,body(reply),teacher,id,teacher);
        if (count!=1) throw conflict("Yêu cầu đã được trả lời hoặc ngoài phạm vi giảng dạy.");
        return ok(Map.of("sent",true));
    }

    private static <T> ResponseWrapper<T> ok(T data) {
        return new ResponseWrapper<T>().setStatusCode(200).setData(data);
    }
}
