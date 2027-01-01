package com.example.smsbe.workflow;

import com.example.smsbe.access.Access;
import com.example.smsbe.response.ResponseWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;

import static com.example.smsbe.workflow.AcademicWorkflow.bad;
import static com.example.smsbe.workflow.AcademicWorkflow.conflict;

@RestController
@RequestMapping("/v1/workflow/assessment-plan")
class AssessmentPlanController {
    record ScoreType(int id, String name, BigDecimal weight) {}
    record Plan(List<ScoreType> types, List<AssessmentPlan.Requirement> requirements) {}
    record Input(Integer scoreTypeId, Integer count) {}
    record Update(List<Input> requirements) {}

    private final JdbcTemplate db;
    private final Access access;
    private final AcademicWorkflow workflow;

    AssessmentPlanController(JdbcTemplate db, Access access, AcademicWorkflow workflow) {
        this.db = db;
        this.access = access;
        this.workflow = workflow;
    }

    @GetMapping("/{subjectId}")
    ResponseWrapper<Plan> get(@PathVariable int subjectId) {
        access.requireStaff("SCHOOL_WRITE");
        numericSemester(subjectId);
        return new ResponseWrapper<Plan>().setStatusCode(200).setData(plan(subjectId));
    }

    @PutMapping("/{subjectId}")
    @Transactional
    ResponseWrapper<Plan> put(@PathVariable int subjectId, @RequestBody Update body) {
        access.requireStaff("SCHOOL_WRITE");
        int semesterId = numericSemester(subjectId);
        if (AcademicWorkflow.entryClosed(workflow.semester(semesterId, true))) {
            throw conflict("Đã kết thúc nhập điểm. Kế hoạch cột điểm đã khóa.");
        }
        numericSemester(subjectId);
        var current = plan(subjectId);
        var allowed = new LinkedHashMap<Integer,ScoreType>();
        for (var type : current.types()) allowed.put(type.id(), type);
        for (var item : current.requirements()) {
            allowed.put(item.scoreTypeId(), new ScoreType(item.scoreTypeId(), item.name(), item.weight()));
        }
        var next = new LinkedHashMap<Integer,Integer>();
        if (body.requirements() == null) throw bad("Thiếu kế hoạch cột điểm.");
        for (var input : body.requirements()) {
            if (input == null || input.count() == null || input.count() < 1
                    || input.count() > AssessmentPlan.MAX_COLUMNS || !allowed.containsKey(input.scoreTypeId())
                    || next.putIfAbsent(input.scoreTypeId(), input.count()) != null) {
                throw bad("Chọn loại kiểm tra hợp lệ và nhập từ 1 đến 30 cột cho mỗi loại.");
            }
        }
        for (var entry : next.entrySet()) {
            if (db.queryForObject("""
                    SELECT COUNT(*) FROM class_grading_rule WHERE semester_subject_id=?
                    AND score_type_id=? AND best_count < ?
                    """, Integer.class, subjectId, entry.getKey(), entry.getValue()) > 0)
                throw bad("Có lớp đang lấy ít điểm hơn mức tối thiểu mới. Cần điều chỉnh cách tính của lớp trước.");
        }
        db.update("DELETE FROM assessment_requirement WHERE semester_subject_id=?", subjectId);
        if (!next.isEmpty()) db.batchUpdate("""
                INSERT INTO assessment_requirement(semester_subject_id,score_type_id,required_count,type_name,weight)
                VALUES (?,?,?,?,?)
                """, next.entrySet().stream().map(entry -> {
            var type = allowed.get(entry.getKey());
            return new Object[]{subjectId, type.id(), entry.getValue(), type.name(), type.weight()};
        }).toList());
        return new ResponseWrapper<Plan>().setStatusCode(200).setData(plan(subjectId));
    }

    private int numericSemester(int subjectId) {
        return workflow.one("SELECT semester_id FROM semester_subject WHERE id=? AND is_active=TRUE AND qualitative=FALSE",
                (rs, i) -> rs.getInt(1), subjectId);
    }

    private Plan plan(int subjectId) {
        return new Plan(db.query("SELECT id,name,weight FROM score_type WHERE is_active=TRUE ORDER BY id",
                (rs, i) -> new ScoreType(rs.getInt(1), rs.getString(2), rs.getBigDecimal(3))),
                AssessmentPlan.read(db, subjectId));
    }
}
