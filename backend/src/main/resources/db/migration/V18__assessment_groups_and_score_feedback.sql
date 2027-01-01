-- Keep the previous calculation for every existing gradebook.
ALTER TABLE class_grading_rule ADD COLUMN group_average BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE student_score_feedback (
    id INT AUTO_INCREMENT PRIMARY KEY,
    student_id INT NOT NULL,
    score_sheet_id INT NOT NULL,
    original_score DECIMAL(4,2) NOT NULL,
    question VARCHAR(500) NOT NULL,
    submitted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reply VARCHAR(500),
    answered_by INT,
    answered_at TIMESTAMP NULL,
    pending_sheet INT GENERATED ALWAYS AS (IF(answered_at IS NULL,score_sheet_id,NULL)) STORED,
    UNIQUE KEY uq_feedback_open(student_id,pending_sheet),
    FOREIGN KEY (student_id) REFERENCES student(id),
    FOREIGN KEY (score_sheet_id) REFERENCES score_sheet(id),
    FOREIGN KEY (answered_by) REFERENCES app_user(id)
);
