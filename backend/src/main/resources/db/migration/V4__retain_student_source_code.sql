ALTER TABLE student
    ADD COLUMN source_code varchar(100) COLLATE utf8mb4_0900_as_ci NULL AFTER id,
    ADD CONSTRAINT uq_student_source_code UNIQUE (source_code);
