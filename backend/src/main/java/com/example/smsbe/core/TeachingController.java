package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/teaching")
public class TeachingController {
    private static final String QUERY="""
            SELECT a.*,u.display_name AS teacher_name,c.name AS class_name,s.subject_name,
                   se.school_year_id,c.semester_id,se.term
            FROM teaching_assignment a JOIN app_user u ON a.teacher_user_id=u.id
            JOIN class_term c ON c.id=a.class_term_id JOIN semester_subject s ON s.id=a.semester_subject_id
            JOIN semester se ON c.semester_id=se.id
            """;
    private static final RowMapper<Assignment> ASSIGNMENT=(r,n)->new Assignment(r.getInt("id"),r.getInt("teacher_user_id"),
            r.getInt("class_term_id"),r.getInt("semester_subject_id"),r.getBoolean("is_active"),r.getString("teacher_name"),
            r.getString("class_name"),r.getString("subject_name"),r.getInt("school_year_id"),r.getInt("semester_id"),r.getInt("term")+1);

    record Teacher(int id,String displayName,String username) {}
    record Assignment(int id,int teacherUserId,int classTermId,int semesterSubjectId,boolean active,String teacherName,
                      String className,String subjectName,int schoolYearId,int semesterId,int term) {}
    record Homeroom(int semesterId, int term, String year, String className) {}
    record TeacherProfile(Teacher teacher, boolean active, List<Homeroom> homerooms, List<Assignment> assignments) {}
    record Input(Integer teacherUserId,Integer classTermId,Integer semesterSubjectId,Boolean active) {}

    private final JdbcTemplate db;
    private final Access access;

    public TeachingController(JdbcTemplate db,Access access) { this.db=db;this.access=access; }

    @GetMapping
    ResponseWrapper<List<Assignment>> assignments() {
        var actor=access.require("TEACHING_VIEW");
        String order=" ORDER BY se.start_date DESC,c.name,s.subject_name,u.display_name,a.id";
        return data(Access.TEACHER.equals(actor.role())?db.query(QUERY+" WHERE a.teacher_user_id=?"+order,ASSIGNMENT,actor.id())
                :db.query(QUERY+order,ASSIGNMENT));
    }

    @GetMapping("/teachers")
    ResponseWrapper<List<Teacher>> teachers() {
        requireWriter();
        return data(db.query("""
                SELECT u.id,u.display_name,u.username FROM app_user u JOIN app_role r ON r.id=u.role_id
                WHERE r.code='TEACHER' AND u.is_active=TRUE ORDER BY u.display_name,u.id
                """,(r,n)->new Teacher(r.getInt(1),r.getString(2),r.getString(3))));
    }

    @GetMapping("/teachers/{id}")
    @Transactional(readOnly=true)
    ResponseWrapper<TeacherProfile> profile(@PathVariable int id) {
        access.requireStaff("TEACHING_VIEW");
        var homerooms = db.query("""
                SELECT s.id,s.term+1,y.year,c.name FROM class_term c JOIN semester s ON s.id=c.semester_id
                JOIN school_year y ON y.id=s.school_year_id
                WHERE c.homeroom_teacher_id=? ORDER BY y.year DESC,s.term,c.name
                """, (rs,n)->new Homeroom(rs.getInt(1),rs.getInt(2),rs.getString(3),rs.getString(4)),id);
        var assignments = db.query(QUERY+" WHERE a.teacher_user_id=? ORDER BY se.start_date DESC,c.name,s.subject_name",
                ASSIGNMENT,id);
        return data(one(db,"""
                SELECT u.id,u.display_name,u.username,u.is_active FROM app_user u
                JOIN app_role r ON r.id=u.role_id WHERE u.id=? AND r.code='TEACHER'
                """, (rs,n)->new TeacherProfile(new Teacher(rs.getInt(1),rs.getString(2),rs.getString(3)),
                rs.getBoolean(4),homerooms,assignments),"giáo viên",id));
    }

    @PostMapping
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<Assignment> assign(@RequestBody Input body) {
        requireWriter();
        if (body.teacherUserId()==null||body.classTermId()==null||body.semesterSubjectId()==null) {
            throw bad("Phải chọn giáo viên, lớp và môn.");
        }
        int semester=one(db,"SELECT semester_id FROM class_term WHERE id=?",(r,n)->r.getInt(1),"lớp",body.classTermId());
        SchoolController.requireEditable(SchoolController.findSemester(db,semester,true));
        if (one(db,"SELECT semester_id FROM semester_subject WHERE id=? AND is_active=TRUE",(r,n)->r.getInt(1),"môn học theo học kỳ",body.semesterSubjectId())!=semester) {
            throw bad("Môn và lớp phải thuộc cùng học kỳ.");
        }
        teacher(body.teacherUserId());
        if (!Boolean.FALSE.equals(body.active())) ensureVacant(body.classTermId(),body.semesterSubjectId(),0);
        int id=insert(db,"INSERT INTO teaching_assignment(teacher_user_id,class_term_id,semester_subject_id,is_active) VALUES(?,?,?,?)",
                body.teacherUserId(),body.classTermId(),body.semesterSubjectId(),!Boolean.FALSE.equals(body.active()));
        return data(find(id));
    }

    @PutMapping("/{id}")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ResponseWrapper<Assignment> state(@PathVariable int id,@RequestBody Input body) {
        requireWriter();
        if (body.active()==null) throw bad("Thiếu trạng thái phân công.");
        Assignment old=find(id);
        SchoolController.requireEditable(SchoolController.findSemester(db,old.semesterId(),true));
        if (body.active()) {
            teacher(old.teacherUserId());
            ensureVacant(old.classTermId(),old.semesterSubjectId(),id);
        }
        db.update("UPDATE teaching_assignment SET is_active=? WHERE id=?",body.active(),id);
        return data(find(id));
    }

    private void ensureVacant(int room, int subject, int except) {
        var active = db.queryForList("""
                SELECT u.display_name FROM teaching_assignment a JOIN app_user u ON u.id=a.teacher_user_id
                WHERE a.class_term_id=? AND a.semester_subject_id=? AND a.is_active AND a.id<>?
                """,String.class,room,subject,except);
        if (!active.isEmpty()) throw conflict("Môn này đã phân công cho "+String.join(", ",active)+". Hãy dừng phân công cũ trước.");
    }

    private void teacher(int id) {
        one(db,"""
                SELECT u.id FROM app_user u JOIN app_role r ON r.id=u.role_id
                WHERE u.id=? AND r.code='TEACHER' AND u.is_active=TRUE
                """,(r,n)->r.getInt(1),"tài khoản giáo viên đang hoạt động",id);
    }

    private void requireWriter() {
        access.requireStaff("TEACHING_WRITE");
    }

    private Assignment find(int id) { return one(db,QUERY+" WHERE a.id=?",ASSIGNMENT,"phân công",id); }
}
