CREATE TABLE class_grading_rule (
    class_term_id INT NOT NULL,
    semester_subject_id INT NOT NULL,
    score_type_id INT NOT NULL,
    type_name VARCHAR(100) NOT NULL,
    weight DECIMAL(8,3) NOT NULL,
    best_count INT NULL,
    PRIMARY KEY (class_term_id, semester_subject_id, score_type_id),
    FOREIGN KEY (class_term_id) REFERENCES class_term(id) ON DELETE CASCADE,
    FOREIGN KEY (semester_subject_id) REFERENCES semester_subject(id) ON DELETE CASCADE,
    FOREIGN KEY (score_type_id) REFERENCES score_type(id),
    CHECK (weight > 0 AND (best_count IS NULL OR best_count BETWEEN 1 AND 30))
);

-- Existing co-teaching conflicts must be resolved by staff. Serialize new
-- assignments on the semester row, including reactivation and bulk imports.
CREATE INDEX ix_assignment_scope ON teaching_assignment(class_term_id,semester_subject_id,is_active);
