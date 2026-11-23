INSERT INTO app_role (id, code, name) VALUES
  (1, 'ADMIN', 'Quản trị'), (2, 'ACADEMIC_STAFF', 'Giáo vụ'),
  (3, 'TEACHER', 'Giáo viên'), (4, 'STUDENT', 'Học sinh');

INSERT INTO permission (code, name) VALUES
  ('USER_MANAGE', 'Quản lý tài khoản'), ('ROLE_MANAGE', 'Cấu hình quyền'),
  ('STUDENT_VIEW', 'Tra cứu hồ sơ'), ('STUDENT_WRITE', 'Quản lý hồ sơ'),
  ('SCHOOL_VIEW', 'Xem năm học'), ('SCHOOL_WRITE', 'Quản lý năm học và lớp'),
  ('ROSTER_VIEW', 'Xem danh sách lớp'), ('ROSTER_WRITE', 'Lập danh sách lớp'),
  ('CONFIG_VIEW', 'Xem quy định'), ('CONFIG_WRITE', 'Thay đổi quy định'),
  ('TEACHING_VIEW', 'Xem phân công'), ('TEACHING_WRITE', 'Phân công giảng dạy'),
  ('GRADE_VIEW', 'Xem bảng điểm'), ('GRADE_WRITE', 'Nhập điểm nháp'),
  ('GRADE_LOCK', 'Chốt điểm'), ('GRADE_REQUEST', 'Gửi đơn sửa điểm'),
  ('GRADE_APPROVE', 'Duyệt sửa điểm'), ('REPORT_VIEW', 'Xem báo cáo'),
  ('REPORT_PUBLISH', 'Phát hành báo cáo'), ('SELF_VIEW', 'Xem hồ sơ và điểm cá nhân');

INSERT INTO role_permission (role_id, permission_id)
SELECT 1,id FROM permission WHERE code <> 'SELF_VIEW';
INSERT INTO role_permission (role_id, permission_id)
SELECT 2,id FROM permission WHERE code IN ('STUDENT_VIEW','STUDENT_WRITE','SCHOOL_VIEW','SCHOOL_WRITE','ROSTER_VIEW',
  'ROSTER_WRITE','CONFIG_VIEW','TEACHING_VIEW','TEACHING_WRITE','GRADE_VIEW','GRADE_APPROVE','REPORT_VIEW','REPORT_PUBLISH');
INSERT INTO role_permission (role_id, permission_id)
SELECT 3,id FROM permission WHERE code IN ('SCHOOL_VIEW','ROSTER_VIEW','CONFIG_VIEW','TEACHING_VIEW',
  'GRADE_VIEW','GRADE_WRITE','GRADE_LOCK','GRADE_REQUEST');
INSERT INTO role_permission (role_id, permission_id) SELECT 4,id FROM permission WHERE code='SELF_VIEW';

INSERT INTO grade (id, grade) VALUES (1,10),(2,11),(3,12);
INSERT INTO global_config (config_key, `value`) VALUES
  ('minAge','15'), ('maxAge','20'), ('maxTotal','40'), ('minScorePass','5'),
  ('termPassScore','5'), ('scoreScale','1'), ('subjectFormula','WEIGHTED_PER_SCORE');
INSERT INTO subject (id, name, weight) VALUES
  ('TOAN','Toán',1), ('VAN','Văn',1), ('LY','Lý',1), ('HOA','Hóa',1), ('SINH','Sinh',1),
  ('SU','Sử',1), ('DIA','Địa',1), ('DD','Đạo Đức',1), ('TD','Thể Dục',1);
INSERT INTO score_type (id, name, weight) VALUES (1,'15 phút',1),(2,'Một tiết',2);
