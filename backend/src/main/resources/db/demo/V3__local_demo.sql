INSERT INTO school_year (id, year, is_current) VALUES (1,'2026–2027',TRUE);
INSERT INTO semester (id,school_year_id,term,start_date,end_date,status) VALUES
  (1,1,0,'2026-09-01','2027-01-10','OPEN'), (2,1,1,'2027-01-11','2027-05-31','PLANNED');
INSERT INTO class_term (id,semester_id,grade_id,name) VALUES
  (1,1,1,'10A1'), (2,1,1,'10A2'), (3,2,1,'10A1'), (4,2,1,'10A2');
INSERT INTO student (id,name,gender,dob,address,email,admitted_on) VALUES
  (1,'Học sinh Mẫu 01','F','2010-07-04','Địa chỉ mô phỏng 01','hocsinh01@example.test','2026-09-01'),
  (2,'Học sinh Mẫu 02','M','2010-02-10','Địa chỉ mô phỏng 02','hocsinh02@example.test','2026-09-01'),
  (3,'Học sinh Mẫu 03','F','2010-08-11','Địa chỉ mô phỏng 03','hocsinh03@example.test','2026-09-01');
INSERT INTO class_detail (class_term_id,student_id,valid_from) VALUES
  (1,1,'2026-09-01 00:00:00'), (1,2,'2026-09-01 00:00:00');
INSERT INTO semester_subject (id,semester_id,subject_id,subject_name,weight) VALUES
  (1,1,'TOAN','Toán',1),(2,1,'VAN','Văn',1),(3,2,'TOAN','Toán',1),(4,2,'VAN','Văn',1);

-- Cùng mật khẩu demo cục bộ. Migration này chỉ bật khi chạy cấu hình demo.
SET @demo_hash = '$2a$10$4wUH5T8RZSkSh5B2gRFvCeYPP5rNbuLy2P5WnHQtpApwgZlkC1dfG';
INSERT INTO app_user (id,role_id,student_id,display_name,username,password_hash) VALUES
  (1,1,NULL,'Quản trị Demo','admin',@demo_hash), (2,2,NULL,'Giáo vụ Demo','giaovu',@demo_hash),
  (3,3,NULL,'Giáo viên Demo','giaovien',@demo_hash), (4,4,1,'Học sinh Mẫu 01','hocsinh',@demo_hash);
INSERT INTO teaching_assignment (teacher_user_id,class_term_id,semester_subject_id) VALUES (3,1,1);
INSERT INTO score_type (id,name,weight) VALUES (3,'Cuối kỳ',3);

INSERT INTO score_sheet (id,class_term_id,semester_subject_id,score_type_id,column_no,assessed_on,
    applied_type_name,applied_weight,locked_at,locked_by_user_id) VALUES
  (1,1,1,1,1,'2026-10-05','15 phút',1,'2026-10-05 14:00:00',3),
  (2,1,1,2,1,'2026-10-20','Một tiết',2,'2026-10-20 14:00:00',3),
  (3,1,2,2,1,'2026-10-20','Một tiết',2,'2026-10-20 14:00:00',1);
INSERT INTO score_entry (score_sheet_id,student_id,score) VALUES
  (1,1,9.00),(1,2,3.00),(2,1,8.00),(2,2,4.00),(3,1,7.00),(3,2,5.00);
