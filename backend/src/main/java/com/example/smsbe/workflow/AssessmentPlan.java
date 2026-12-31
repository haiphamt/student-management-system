package com.example.smsbe.workflow;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

final class AssessmentPlan {
    static final int MAX_COLUMNS = 30;

    record Requirement(int scoreTypeId, String name, BigDecimal weight, int count) {}
    record MissingSlot(int classId, int subjectId, int scoreTypeId, int number, String name, BigDecimal weight) {
        String label() {
            return name + " " + number + " (chưa tạo cột)";
        }
    }

    static List<Requirement> read(JdbcTemplate db, int subjectId) {
        return db.query("""
                SELECT score_type_id,type_name,weight,required_count FROM assessment_requirement
                WHERE semester_subject_id=? ORDER BY score_type_id
                """, (rs, i) -> new Requirement(rs.getInt(1), rs.getString(2), rs.getBigDecimal(3), rs.getInt(4)), subjectId);
    }

    static List<MissingSlot> missing(JdbcTemplate db, int semesterId, Integer classId, LocalDate through) {
        return db.query("""
                WITH RECURSIVE slots(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM slots WHERE n<30)
                SELECT c.id, ss.id, p.score_type_id, slots.n, p.type_name, p.weight
                FROM class_term c JOIN semester_subject ss ON ss.semester_id=c.semester_id
                JOIN assessment_requirement p ON p.semester_subject_id=ss.id
                JOIN slots ON slots.n<=p.required_count
                LEFT JOIN score_sheet sheet ON sheet.class_term_id=c.id AND sheet.semester_subject_id=ss.id
                  AND sheet.score_type_id=p.score_type_id AND sheet.column_no=slots.n AND sheet.assessed_on<=?
                WHERE c.semester_id=? AND (? IS NULL OR c.id=?) AND ss.is_active=TRUE AND ss.qualitative=FALSE
                  AND sheet.id IS NULL
                ORDER BY c.id,ss.id,p.score_type_id,slots.n
                """, (rs, i) -> new MissingSlot(rs.getInt(1), rs.getInt(2), rs.getInt(3),
                rs.getInt(4), rs.getString(5), rs.getBigDecimal(6)), through, semesterId, classId, classId);
    }

    private AssessmentPlan() {}
}
