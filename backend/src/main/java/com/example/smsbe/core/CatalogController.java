package com.example.smsbe.core;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.smsbe.core.Api.*;

@RestController
@RequestMapping("/v1/config")
public class CatalogController {
    record Grade(int id,int grade) {}
    record Subject(String id,String subject,BigDecimal efficient) {}
    record ScoreType(int id,String type,BigDecimal weight,boolean referenced) {}
    record ScoreTypeInput(String type,BigDecimal weight) {}

    private static final Map<String,String> PARAMS=Map.of("minage","minAge","maxage","maxAge","minscorepass","minScorePass","maxtotal","maxTotal");
    private static final Set<Integer> GRADES=Set.of(10,11,12);
    private final JdbcTemplate db;
    private final Access access;

    public CatalogController(JdbcTemplate db,Access access) { this.db=db;this.access=access; }

    @GetMapping("/{parameter:minage|maxage|minscorepass|maxtotal}")
    ResponseWrapper<BigDecimal> number(@PathVariable String parameter) {
        access.require("CONFIG_VIEW");
        return data(getNumber(PARAMS.get(parameter)));
    }

    @PutMapping("/{parameter:minage|maxage|minscorepass|maxtotal}")
    @Transactional
    ResponseWrapper<BigDecimal> putNumber(@PathVariable String parameter,@RequestBody BigDecimal value) {
        access.require("CONFIG_WRITE");
        if (value==null) throw bad("Thiếu giá trị tham số.");
        db.queryForList("SELECT config_key FROM global_config ORDER BY config_key FOR UPDATE");
        switch (parameter) {
            case "minage" -> { if (!whole(value,0,120)||value.compareTo(getNumber("maxAge"))>0) throw bad("Tuổi tối thiểu phải nhỏ hơn hoặc bằng tuổi tối đa."); }
            case "maxage" -> { if (!whole(value,0,120)||value.compareTo(getNumber("minAge"))<0) throw bad("Tuổi tối đa phải lớn hơn hoặc bằng tuổi tối thiểu."); }
            case "minscorepass" -> { if (!SchoolController.validScore(value)) throw bad("Điểm đạt phải từ 0 đến 10."); }
            case "maxtotal" -> { if (!whole(value,1,2000)) throw bad("Sĩ số tối đa phải là số nguyên dương."); }
            default -> throw bad("Tham số không hợp lệ.");
        }
        db.update("INSERT INTO global_config(config_key,value) VALUES(?,?) ON DUPLICATE KEY UPDATE value=?",
                PARAMS.get(parameter),value.toPlainString(),value.toPlainString());
        return data(value);
    }

    private BigDecimal getNumber(String key) {
        return one(db,"SELECT value FROM global_config WHERE config_key=?",(r,n)->new BigDecimal(r.getString(1)),"tham số",key);
    }

    private boolean whole(BigDecimal value,int min,int max) {
        return value.stripTrailingZeros().scale()<=0 && value.compareTo(BigDecimal.valueOf(min))>=0 && value.compareTo(BigDecimal.valueOf(max))<=0;
    }

    @GetMapping("/grade") ResponseWrapper<List<Grade>> grades() {
        access.require("CONFIG_VIEW");return data(listGrades());
    }

    @PostMapping("/grade") ResponseWrapper<List<Grade>> createGrade(@RequestBody Integer grade) {
        access.require("CONFIG_WRITE");validGrade(grade);
        db.update("INSERT INTO grade(grade) VALUES(?)",grade);return data(listGrades());
    }

    @PutMapping("/grade/{id}") ResponseWrapper<List<Grade>> updateGrade(@PathVariable int id,@RequestBody Integer grade) {
        access.require("CONFIG_WRITE");validGrade(grade);
        db.update("UPDATE grade SET grade=? WHERE id=?",grade,id);return data(listGrades());
    }

    @DeleteMapping("/grade/{id}") ResponseWrapper<List<Grade>> removeGrade(@PathVariable int id) {
        access.require("CONFIG_WRITE");db.update("DELETE FROM grade WHERE id=?",id);return data(listGrades());
    }

    private List<Grade> listGrades() {
        return db.query("SELECT id,grade FROM grade ORDER BY grade",(r,n)->new Grade(r.getInt(1),r.getInt(2)));
    }

    private void validGrade(Integer grade) {
        if (grade==null||!GRADES.contains(grade)) throw bad("Khối lớp phải là 10, 11 hoặc 12.");
    }

    @GetMapping("/subject") ResponseWrapper<List<Subject>> subjects() {
        access.require("CONFIG_VIEW");return data(listSubjects());
    }

    @PostMapping("/subject") ResponseWrapper<List<Subject>> createSubject(@RequestBody Subject body) {
        access.require("CONFIG_WRITE");
        db.update("INSERT INTO subject(id,name,weight) VALUES(?,?,?)",required(body.id(),255,"Mã môn"),
                required(body.subject(),255,"Tên môn"),weight(body.efficient()));
        return data(listSubjects());
    }

    @PutMapping("/subject/{id}") ResponseWrapper<List<Subject>> updateSubject(@PathVariable String id,@RequestBody Subject body) {
        access.require("CONFIG_WRITE");
        db.update("UPDATE subject SET name=?,weight=? WHERE id=?",required(body.subject(),255,"Tên môn"),weight(body.efficient()),id);
        return data(listSubjects());
    }

    @DeleteMapping("/subject/{id}") ResponseWrapper<List<Subject>> removeSubject(@PathVariable String id) {
        access.require("CONFIG_WRITE");db.update("UPDATE subject SET is_active=FALSE WHERE id=?",id);return data(listSubjects());
    }

    private List<Subject> listSubjects() {
        return db.query("SELECT id,name,weight FROM subject WHERE is_active=TRUE ORDER BY name",(r,n)->new Subject(r.getString(1),r.getString(2),r.getBigDecimal(3)));
    }

    @GetMapping("/scoreType") ResponseWrapper<List<ScoreType>> scoreTypes() {
        access.require("CONFIG_VIEW");return data(listTypes());
    }

    @PostMapping("/scoreType") ResponseWrapper<List<ScoreType>> createScoreType(@RequestBody ScoreTypeInput body) {
        access.require("CONFIG_WRITE");
        var name = required(body.type(), 100, "Loại kiểm tra");
        var coefficient = weight(body.weight());
        int restored = db.update("UPDATE score_type SET name=?,weight=?,is_active=TRUE WHERE name=? AND is_active=FALSE",
                name, coefficient, name);
        if (restored == 0) {
            db.update("INSERT INTO score_type(name,weight) VALUES(?,?)", name, coefficient);
        }
        return data(listTypes());
    }

    @PutMapping("/scoreType/{id}") ResponseWrapper<List<ScoreType>> updateScoreType(@PathVariable int id,@RequestBody ScoreTypeInput body) {
        access.require("CONFIG_WRITE");db.update("UPDATE score_type SET name=?,weight=? WHERE id=?",required(body.type(),100,"Loại kiểm tra"),weight(body.weight()),id);
        return data(listTypes());
    }

    @DeleteMapping("/scoreType/{id}")
    @Transactional
    ResponseWrapper<List<ScoreType>> removeScoreType(@PathVariable int id) {
        access.require("CONFIG_WRITE");
        try {
            db.update("DELETE FROM score_type WHERE id=? AND is_active=TRUE",id);
        } catch (DataIntegrityViolationException error) {
            throw conflict("Loại kiểm tra đã được dùng trong bảng điểm nên không thể xóa.");
        }
        return data(listTypes());
    }

    private List<ScoreType> listTypes() {
        return db.query("""
                SELECT t.id,t.name,t.weight,EXISTS (SELECT 1 FROM score_sheet s WHERE s.score_type_id=t.id) AS in_use
                FROM score_type t WHERE t.is_active=TRUE ORDER BY t.id
                """,(r,n)->new ScoreType(r.getInt(1),r.getString(2),r.getBigDecimal(3),r.getBoolean("in_use")));
    }
}
