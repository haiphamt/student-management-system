ALTER TABLE subject ADD COLUMN qualitative BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE semester_subject ADD COLUMN qualitative BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE subject
SET qualitative=TRUE
WHERE id IN ('GDTC','TD') OR
      REGEXP_REPLACE(LOWER(TRIM(name)), '[[:punct:][:space:]]+', ' ') COLLATE utf8mb4_0900_ai_ci IN (
          'giao duc the chat', 'the duc', 'nghe thuat', 'am nhac', 'mi thuat', 'my thuat',
          'noi dung giao duc cua dia phuong', 'giao duc dia phuong', 'hoat dong trai nghiem huong nghiep'
      );

-- Keep numeric grades usable for historical subjects that already have a score sheet.
UPDATE semester_subject ss JOIN subject s ON s.id=ss.subject_id
SET ss.qualitative=TRUE
WHERE s.qualitative=TRUE AND NOT EXISTS (
    SELECT 1 FROM score_sheet sheet WHERE sheet.semester_subject_id=ss.id
);

CREATE TABLE assessment_requirement (
    semester_subject_id INT NOT NULL,
    score_type_id INT NOT NULL,
    required_count INT NOT NULL,
    type_name VARCHAR(100) NOT NULL,
    weight DECIMAL(8,3) NOT NULL,
    PRIMARY KEY (semester_subject_id, score_type_id),
    CONSTRAINT fk_requirement_subject FOREIGN KEY (semester_subject_id) REFERENCES semester_subject(id) ON DELETE CASCADE,
    CONSTRAINT fk_requirement_type FOREIGN KEY (score_type_id) REFERENCES score_type(id) ON DELETE RESTRICT,
    CONSTRAINT ck_requirement_count CHECK (required_count BETWEEN 1 AND 30)
);
