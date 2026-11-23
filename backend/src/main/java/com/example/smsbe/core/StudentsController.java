package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/student")
public class StudentsController {
    static final RowMapper<Student> STUDENT=(r,n)->new Student(r.getInt("id"),r.getString("name"),r.getString("gender"),
            r.getObject("dob",LocalDate.class),r.getString("email"),r.getString("address"),r.getString("status"),
            r.getObject("admitted_on",LocalDate.class),r.getString("source_code"));

    record Student(int id,String name,String gender,LocalDate dob,String email,String address,String status,LocalDate admittedOn,
                   String sourceCode) {}
    record StudentInput(String name,String gender,LocalDate dob,String email,String address,String status,LocalDate admittedOn) {}
    record Page<T>(long totalItems,long totalPages,int page,int size,List<T> content) {}

    private final JdbcTemplate db;
    private final Access access;

    public StudentsController(JdbcTemplate db,Access access) { this.db=db;this.access=access; }

    @GetMapping
    @Transactional(readOnly=true)
    ResponseWrapper<Page<Student>> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,
                                         @RequestParam(defaultValue="") String keyword,
                                         @RequestParam(required=false) Integer classTermId) {
        access.requireStaff("STUDENT_VIEW");
        if (page<0||size<1||size>100||keyword.length()>255||(classTermId!=null&&classTermId<1)) {
            throw bad("Tham số tìm kiếm không hợp lệ.");
        }
        String pattern="%"+keyword.trim().replace("!","!!").replace("%","!%").replace("_","!_")+"%";
        String where="""
                 FROM student st WHERE st.deleted_at IS NULL
                 AND (st.name LIKE ? ESCAPE '!' OR CAST(st.id AS CHAR)=? OR st.source_code=?)
                 AND (? IS NULL OR EXISTS (
                     SELECT 1 FROM class_detail cd
                     WHERE cd.student_id=st.id AND cd.class_term_id=? AND cd.valid_to IS NULL))
                """;
        long count=db.queryForObject("SELECT COUNT(*)"+where,Long.class,pattern,keyword.trim(),keyword.trim(),classTermId,classTermId);
        List<Student> students=db.query("SELECT st.*"+where+" ORDER BY st.id DESC LIMIT ? OFFSET ?",
                STUDENT,pattern,keyword.trim(),keyword.trim(),classTermId,classTermId,size,(long) page*size);
        return data(new Page<>(count,(count+size-1)/size,page,size,students));
    }

    @GetMapping("/{id}")
    ResponseWrapper<Student> student(@PathVariable int id) {
        var actor=access.requireAny("STUDENT_VIEW","SELF_VIEW");
        if (Access.TEACHER.equals(actor.role()) || (Access.STUDENT.equals(actor.role()) && (actor.studentId()==null||actor.studentId()!=id))) {
            throw Access.forbidden();
        }
        return data(find(id));
    }

    @GetMapping("/me")
    ResponseWrapper<Student> me() {
        var actor=access.require("SELF_VIEW");
        if (actor.studentId()==null) throw Access.forbidden();
        return data(find(actor.studentId()));
    }

    @PostMapping
    @Transactional
    ResponseWrapper<Student> create(@RequestBody StudentInput body) {
        access.requireStaff("STUDENT_WRITE");
        LocalDate admitted=body.admittedOn()==null?LocalDate.now():body.admittedOn();
        StudentInput valid=validate(body,admitted);
        int id=insert(db,"INSERT INTO student(name,gender,dob,email,address,status,admitted_on) VALUES (?,?,?,?,?,?,?)",
                valid.name(),valid.gender(),valid.dob(),valid.email(),valid.address(),valid.status(),admitted);
        return data(find(id));
    }

    @PutMapping("/{id}")
    @Transactional
    ResponseWrapper<Student> update(@PathVariable int id,@RequestBody StudentInput body) {
        access.requireStaff("STUDENT_WRITE");
        Student old=one(db,"SELECT * FROM student WHERE id=? AND deleted_at IS NULL FOR UPDATE",STUDENT,"học sinh",id);
        LocalDate admitted=body.admittedOn()==null?old.admittedOn():body.admittedOn();
        if (!old.admittedOn().equals(admitted)) {
            Long count=db.queryForObject("SELECT COUNT(*) FROM class_detail WHERE student_id=?",Long.class,id);
            if (count!=null&&count>0) throw conflict("Học sinh đã phân lớp, không thể đổi ngày tiếp nhận.");
        }
        StudentInput valid=validate(body,admitted);
        db.update("UPDATE student SET name=?,gender=?,dob=?,email=?,address=?,status=?,admitted_on=? WHERE id=?",
                valid.name(),valid.gender(),valid.dob(),valid.email(),valid.address(),valid.status(),admitted,id);
        return data(find(id));
    }

    @DeleteMapping("/{id}")
    @Transactional
    ResponseWrapper<Void> delete(@PathVariable int id) {
        access.requireStaff("STUDENT_WRITE");
        one(db,"SELECT * FROM student WHERE id=? AND deleted_at IS NULL FOR UPDATE",STUDENT,"học sinh",id);
        long dependencies=db.queryForObject("""
                SELECT (SELECT COUNT(*) FROM class_detail WHERE student_id=?)
                    + (SELECT COUNT(*) FROM score_entry WHERE student_id=?)
                """,Long.class,id,id);
        if (dependencies>0) throw conflict("Chỉ được xóa học sinh chưa phân lớp và chưa có điểm.");
        db.update("UPDATE app_user SET is_active=FALSE WHERE student_id=?",id);
        db.update("UPDATE student SET status='INACTIVE',deleted_at=CURRENT_TIMESTAMP(6) WHERE id=?",id);
        return data(null);
    }

    private Student find(int id) {
        return one(db,"SELECT * FROM student WHERE id=? AND deleted_at IS NULL",STUDENT,"học sinh",id);
    }

    private StudentInput validate(StudentInput body,LocalDate admitted) {
        String name=required(body.name(),255,"Họ tên");
        String email=required(body.email(),255,"Email").toLowerCase(Locale.ROOT);
        String address=required(body.address(),255,"Địa chỉ");
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw bad("Email không đúng định dạng.");
        if (body.gender()==null||!Set.of("F","M").contains(body.gender())) throw bad("Giới tính không hợp lệ.");
        String status=body.status()==null?"ACTIVE":body.status();
        if (!Set.of("ACTIVE","INACTIVE").contains(status)) throw bad("Trạng thái không hợp lệ.");
        if (body.dob()==null||body.dob().isAfter(admitted)||admitted.isAfter(LocalDate.now())) throw bad("Ngày sinh hoặc ngày tiếp nhận không hợp lệ.");
        var terms=db.query("SELECT * FROM semester WHERE ? BETWEEN start_date AND end_date",SchoolController.SEMESTER,admitted);
        if (terms.size()!=1) throw bad("Ngày tiếp nhận phải thuộc đúng một học kỳ.");
        int age=Period.between(body.dob(),admitted).getYears();
        if (age<terms.get(0).minAge()||age>terms.get(0).maxAge()) throw bad("Tuổi học sinh nằm ngoài quy định của học kỳ tiếp nhận.");
        return new StudentInput(name,body.gender(),body.dob(),email,address,status,admitted);
    }
}
