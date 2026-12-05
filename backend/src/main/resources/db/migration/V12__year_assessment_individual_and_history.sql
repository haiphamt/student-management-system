ALTER TABLE year_assessment_decision ADD COLUMN revision int NOT NULL DEFAULT 0;

CREATE TABLE year_assessment_individual (
  class_term_id int NOT NULL,
  student_id int NOT NULL,
  review json NOT NULL,
  recorded_by int NOT NULL,
  recorded_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (class_term_id, student_id),
  FOREIGN KEY (class_term_id) REFERENCES class_term(id),
  FOREIGN KEY (student_id) REFERENCES student(id),
  FOREIGN KEY (recorded_by) REFERENCES app_user(id)
);

CREATE TABLE year_assessment_history (
  class_term_id int NOT NULL,
  student_id int NOT NULL,
  revision int NOT NULL,
  previous_result json NOT NULL,
  revised_result json NOT NULL,
  reason varchar(1000) NOT NULL,
  revised_by int NOT NULL,
  revised_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (class_term_id, student_id, revision),
  FOREIGN KEY (class_term_id, student_id) REFERENCES year_assessment_decision(class_term_id, student_id),
  FOREIGN KEY (revised_by) REFERENCES app_user(id)
);
