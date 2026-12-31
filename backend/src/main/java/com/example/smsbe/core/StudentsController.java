package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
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
                   String sourceCode) {
        @JsonProperty("studentCode")
        public String studentCode() { return StudentCode.display(id); }
    }
    record StudentInput(String name,String gender,LocalDate dob,String email,String address,String status,LocalDate admittedOn) {}
    record Page<T>(long totalItems,long totalPages,int page,int size,List<T> content) {}
    record Filters(String keyword,Integer classTermId,Integer semesterId,String gender,Integer birthYear,
                   String sortBy,String status,Boolean unassigned) {}
    private record DirectoryQuery(String where,String orderBy,List<Object> parameters) {}

    private final JdbcTemplate db;
    private final Access access;

    public StudentsController(JdbcTemplate db,Access access) { this.db=db;this.access=access; }

    @GetMapping
    @Transactional(readOnly=true)
    ResponseWrapper<Page<Student>> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,
                                        @ModelAttribute Filters filters) {
        access.requireStaff("STUDENT_VIEW");
        if (page<0||size<1||size>100) throw bad("Tham số phân trang không hợp lệ.");
        var query=directory(filters);
        long count=db.queryForObject("SELECT COUNT(*)"+query.where(),Long.class,query.parameters().toArray());
        var args=new ArrayList<>(query.parameters());
        args.add(size);
        args.add((long)page*size);
        var students=db.query("SELECT st.*"+query.where()+" ORDER BY "+query.orderBy()+" LIMIT ? OFFSET ?",STUDENT,args.toArray());
        return data(new Page<>(count,(count+size-1)/size,page,size,students));
    }

    @GetMapping("/export")
    @Transactional(readOnly=true)
    ResponseEntity<byte[]> export(@ModelAttribute Filters filters) throws IOException {
        access.requireStaff("STUDENT_VIEW");
        var query=directory(filters);
        var students=db.query("SELECT st.*"+query.where()+" ORDER BY "+query.orderBy(),STUDENT,query.parameters().toArray());
        return DirectoryWorkbook.download("Danh_sach_hoc_sinh.xlsx",DirectoryWorkbook.students(students));
    }

    private DirectoryQuery directory(Filters filters) {
        String keyword=filters.keyword()==null?"":filters.keyword();
        Integer classTermId=filters.classTermId();
        Integer semesterId=filters.semesterId();
        String gender=filters.gender();
        Integer birthYear=filters.birthYear();
        String sortBy=filters.sortBy();
        String status=filters.status();
        boolean unassigned=Boolean.TRUE.equals(filters.unassigned());
        if (keyword.length()>255||(classTermId!=null&&classTermId<1)||(semesterId!=null&&semesterId<1)) {
            throw bad("Tham số tìm kiếm không hợp lệ.");
        }
        if (unassigned&&(semesterId==null||classTermId!=null)) {
            throw bad("Chọn học kỳ và bỏ chọn lớp để lọc hồ sơ chưa xếp lớp.");
        }
        if (gender!=null&&!Set.of("F","M").contains(gender)) throw bad("Giới tính không hợp lệ.");
        if (status!=null&&!Set.of("ACTIVE","INACTIVE").contains(status)) throw bad("Trạng thái không hợp lệ.");
        if (birthYear!=null&&(birthYear<1000||birthYear>9999)) throw bad("Năm sinh không hợp lệ.");
        String orderBy=sortBy==null ? "st.id DESC" : switch (sortBy) {
            case "recent" -> "st.admitted_on DESC, st.id DESC";
            case "name" -> """
                    SUBSTRING_INDEX(REGEXP_REPLACE(TRIM(st.name), '[[:space:]]+', ' '), ' ', -1) COLLATE utf8mb4_vi_0900_ai_ci,
                    st.name COLLATE utf8mb4_vi_0900_ai_ci, st.id
                    """;
            default -> throw bad("Thứ tự sắp xếp không hợp lệ.");
        };
        String code=keyword.trim();
        Integer generatedId=StudentCode.generatedId(code);
        String legacyCode=generatedId==null?code:null;
        String pattern=generatedId==null?"%"+code.replace("!","!!").replace("%","!%").replace("_","!_")+"%":null;
        String where="""
                 FROM student st WHERE st.deleted_at IS NULL
                 AND (st.name LIKE ? ESCAPE '!' OR st.email LIKE ? ESCAPE '!' OR CAST(st.id AS CHAR)=? OR st.source_code=? OR st.id=?)
                """;
        var parameters=new ArrayList<Object>(Arrays.asList(pattern,pattern,legacyCode,legacyCode,generatedId));
        if (gender!=null) {
            where+=" AND st.gender=?";
            parameters.add(gender);
        }
        if (status!=null) {
            where+=" AND st.status=?";
            parameters.add(status);
        }
        if (birthYear!=null) {
            where+=" AND st.dob BETWEEN ? AND ?";
            parameters.add(LocalDate.of(birthYear,1,1));
            parameters.add(LocalDate.of(birthYear,12,31));
        }
        if (unassigned) {
            where+="""
                AND st.admitted_on<=(SELECT end_date FROM semester WHERE id=?)
                AND NOT EXISTS (
                    SELECT 1 FROM class_detail cd JOIN class_term c ON c.id=cd.class_term_id
                    WHERE cd.student_id=st.id AND c.semester_id=?
                )
                """;
            parameters.add(semesterId);
            parameters.add(semesterId);
        } else if (semesterId!=null) {
            where+="""
                 AND EXISTS (
                     SELECT 1 FROM semester s
                     WHERE s.id=? AND st.admitted_on<=s.end_date
                       AND ((? IS NULL AND st.admitted_on>=s.start_date) OR EXISTS (
                           SELECT 1 FROM class_detail cd JOIN class_term c ON c.id=cd.class_term_id
                           WHERE cd.student_id=st.id AND c.semester_id=s.id AND (? IS NULL OR c.id=?)
                             AND cd.valid_from<DATE_ADD(s.end_date,INTERVAL 1 DAY)
                             AND (cd.valid_to IS NULL OR cd.valid_to>s.start_date)
                       )))
                 """;
            parameters.add(semesterId);
            parameters.add(classTermId);
            parameters.add(classTermId);
            parameters.add(classTermId);
        } else if (classTermId!=null) {
            where+="""
                 AND EXISTS (SELECT 1 FROM class_detail cd
                     WHERE cd.student_id=st.id AND cd.class_term_id=? AND cd.valid_to IS NULL)
                 """;
            parameters.add(classTermId);
        }
        return new DirectoryQuery(where,orderBy,parameters);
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
    ResponseWrapper<Student> create(@RequestBody StudentInput body, @RequestParam(defaultValue="false") boolean confirmDuplicate) {
        access.requireStaff("STUDENT_WRITE");
        LocalDate admitted=body.admittedOn()==null?LocalDate.now():body.admittedOn();
        StudentInput valid=validate(body,admitted);
        validateAdmission(valid,true);
        checkEmail(valid.email(),0);
        if (!confirmDuplicate) checkSimilar(valid,0);
        int id=insert(db,"INSERT INTO student(name,gender,dob,email,address,status,admitted_on) VALUES (?,?,?,?,?,?,?)",
                valid.name(),valid.gender(),valid.dob(),valid.email(),valid.address(),valid.status(),admitted);
        return data(find(id));
    }

    @PutMapping("/{id}")
    @Transactional
    ResponseWrapper<Student> update(@PathVariable int id,@RequestBody StudentInput body, @RequestParam(defaultValue="false") boolean confirmDuplicate) {
        access.requireStaff("STUDENT_WRITE");
        Student old=one(db,"SELECT * FROM student WHERE id=? AND deleted_at IS NULL FOR UPDATE",STUDENT,"học sinh",id);
        LocalDate admitted=body.admittedOn()==null?old.admittedOn():body.admittedOn();
        boolean admissionChanged=!old.admittedOn().equals(admitted);
        if (admissionChanged) {
            Long count=db.queryForObject("SELECT COUNT(*) FROM class_detail WHERE student_id=?",Long.class,id);
            if (count!=null&&count>0) throw conflict("Học sinh đã phân lớp, không thể đổi ngày tiếp nhận.");
        }
        StudentInput valid=validate(body,admitted);
        if (admissionChanged || !old.dob().equals(valid.dob())) validateAdmission(valid,false);
        checkEmail(valid.email(),id);
        if (!confirmDuplicate && (!old.name().equals(valid.name()) || !old.dob().equals(valid.dob()))) checkSimilar(valid,id);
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
        return new StudentInput(name,body.gender(),body.dob(),email,address,status,admitted);
    }

    private void checkSimilar(StudentInput input,int exceptId) {
        var matches=db.queryForList("""
                SELECT id FROM student WHERE deleted_at IS NULL AND dob=? AND id<>?
                  AND REGEXP_REPLACE(TRIM(name),'[[:space:]]+',' ') COLLATE utf8mb4_0900_as_ci = ?
                ORDER BY id LIMIT 4
                """,Integer.class,input.dob(),exceptId,input.name().replaceAll("\\s+"," "));
        if (!matches.isEmpty()) {
            var codes=matches.stream().limit(3).map(StudentCode::display).toList();
            throw conflict("Trùng họ tên và ngày sinh với hồ sơ " + String.join(", ",codes)
                    + (matches.size()>3 ? " và các hồ sơ khác." : "."));
        }
    }

    private void checkEmail(String email,int exceptId) {
        var existing=db.queryForList("SELECT deleted_at IS NULL FROM student WHERE email=? AND id<>?",Boolean.class,email,exceptId);
        if (!existing.isEmpty()) {
            throw conflict(existing.get(0) ? "Email đã được sử dụng. Hãy tra cứu hồ sơ học sinh theo email."
                    : "Email thuộc hồ sơ đã xóa. Hãy liên hệ giáo vụ để kiểm tra.");
        }
    }

    private void validateAdmission(StudentInput student,boolean requireOpen) {
        var terms=db.query("SELECT * FROM semester WHERE ? BETWEEN start_date AND end_date"+(requireOpen?" FOR SHARE":""),
                SchoolController.SEMESTER,student.admittedOn());
        if (terms.size()!=1) throw bad("Ngày tiếp nhận phải thuộc đúng một học kỳ.");
        var semester=terms.get(0);
        if (requireOpen&&!"OPEN".equals(semester.status())) throw conflict("Chỉ được tiếp nhận trực tiếp học sinh trong học kỳ đang mở.");
        int age=Period.between(student.dob(),student.admittedOn()).getYears();
        if (age<semester.minAge()||age>semester.maxAge()) throw bad("Ngày sinh không hợp lệ. Học sinh "+age+" tuổi tại ngày tiếp nhận, yêu cầu từ "
                +semester.minAge()+" đến "+semester.maxAge()+" tuổi.");
    }
}
