ALTER TABLE class_term ADD COLUMN homeroom_teacher_id int NULL,
  ADD CONSTRAINT fk_class_term_homeroom FOREIGN KEY (homeroom_teacher_id) REFERENCES app_user(id);

CREATE TABLE student_attendance (
  class_term_id int NOT NULL,
  attendance_date date NOT NULL,
  student_id int NOT NULL,
  status enum('PRESENT','EXCUSED','UNEXCUSED') NOT NULL,
  recorded_by int NOT NULL,
  PRIMARY KEY (class_term_id, attendance_date, student_id),
  INDEX ix_attendance_student (student_id, attendance_date),
  FOREIGN KEY (class_term_id) REFERENCES class_term(id),
  FOREIGN KEY (student_id) REFERENCES student(id),
  FOREIGN KEY (recorded_by) REFERENCES app_user(id)
);

CREATE TABLE student_conduct (
  semester_id int NOT NULL,
  student_id int NOT NULL,
  level enum('GOOD','FAIR','PASS','FAIL') NOT NULL,
  comment varchar(1000),
  recorded_by int NOT NULL,
  PRIMARY KEY (semester_id, student_id),
  FOREIGN KEY (semester_id) REFERENCES semester(id),
  FOREIGN KEY (student_id) REFERENCES student(id),
  FOREIGN KEY (recorded_by) REFERENCES app_user(id)
);

CREATE TABLE student_subject_assessment (
  semester_subject_id int NOT NULL,
  student_id int NOT NULL,
  outcome enum('PASS','FAIL','EXEMPT') NOT NULL,
  recorded_by int NOT NULL,
  PRIMARY KEY (semester_subject_id, student_id),
  FOREIGN KEY (semester_subject_id) REFERENCES semester_subject(id) ON DELETE CASCADE,
  FOREIGN KEY (student_id) REFERENCES student(id),
  FOREIGN KEY (recorded_by) REFERENCES app_user(id)
);

CREATE TABLE year_assessment_decision (
  class_term_id int NOT NULL,
  student_id int NOT NULL,
  result json NOT NULL,
  confirmed_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  confirmed_by int NOT NULL,
  PRIMARY KEY (class_term_id, student_id),
  FOREIGN KEY (class_term_id) REFERENCES class_term(id),
  FOREIGN KEY (student_id) REFERENCES student(id),
  FOREIGN KEY (confirmed_by) REFERENCES app_user(id)
);

CREATE TABLE year_assessment_recheck (
  class_term_id int NOT NULL,
  student_id int NOT NULL,
  result json NOT NULL,
  recorded_by int NOT NULL,
  PRIMARY KEY (class_term_id, student_id),
  FOREIGN KEY (class_term_id) REFERENCES class_term(id),
  FOREIGN KEY (student_id) REFERENCES student(id),
  FOREIGN KEY (recorded_by) REFERENCES app_user(id)
);

INSERT INTO permission (code, name) VALUES
  ('HOMEROOM_VIEW', 'Xem công tác chủ nhiệm'),
  ('YEAR_ASSESS_CONFIRM', 'Xác nhận kết quả xét cuối năm');
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r JOIN permission p ON
  (p.code='HOMEROOM_VIEW' AND r.code IN ('TEACHER','ACADEMIC_STAFF','SCHOOL_LEADERSHIP'))
  OR (p.code='YEAR_ASSESS_CONFIRM' AND r.code='SCHOOL_LEADERSHIP');
