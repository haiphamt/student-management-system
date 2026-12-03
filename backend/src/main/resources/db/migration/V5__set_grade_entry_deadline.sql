ALTER TABLE semester ADD COLUMN grade_entry_deadline DATETIME NULL;

-- A correction can add an unentered grade after the deadline.
ALTER TABLE score_change_request
    DROP FOREIGN KEY score_change_request_ibfk_1,
    DROP CHECK ck_score_request_revision,
    ADD CONSTRAINT ck_score_request_revision CHECK (expected_revision >= 0),
    ADD CONSTRAINT fk_score_request_sheet FOREIGN KEY (score_sheet_id) REFERENCES score_sheet(id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_score_request_student FOREIGN KEY (student_id) REFERENCES student(id) ON DELETE RESTRICT;

ALTER TABLE score_change_history
    DROP CHECK ck_score_history_values,
    MODIFY old_score DECIMAL(4,2) NULL,
    ADD CONSTRAINT ck_score_history_values CHECK (
        new_score BETWEEN 0 AND 10 AND (old_score IS NULL OR (old_score BETWEEN 0 AND 10 AND old_score <> new_score))
    );
