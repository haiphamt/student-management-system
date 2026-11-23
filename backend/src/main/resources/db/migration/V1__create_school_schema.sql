CREATE TABLE `grade` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `grade` int UNIQUE NOT NULL,
  CONSTRAINT `ck_grade_level` CHECK (grade IN (10, 11, 12))
);

CREATE TABLE `school_year` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `year` varchar(20) UNIQUE NOT NULL,
  `is_current` boolean NOT NULL DEFAULT false
);

CREATE TABLE `semester` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `school_year_id` int NOT NULL,
  `term` tinyint NOT NULL,
  `start_date` date NOT NULL,
  `end_date` date NOT NULL,
  `status` varchar(12) NOT NULL DEFAULT 'PLANNED',
  `min_age` int NOT NULL DEFAULT 15,
  `max_age` int NOT NULL DEFAULT 20,
  `max_class_size` int NOT NULL DEFAULT 40,
  `subject_pass_score` decimal(4,2) NOT NULL DEFAULT 5,
  `term_pass_score` decimal(4,2) NOT NULL DEFAULT 5,
  `score_scale` tinyint NOT NULL DEFAULT 1,
  `subject_formula` varchar(24) NOT NULL DEFAULT 'WEIGHTED_PER_SCORE',
  CONSTRAINT `ck_semester_term` CHECK (term IN (0, 1)),
  CONSTRAINT `ck_semester_dates` CHECK (start_date < end_date),
  CONSTRAINT `ck_semester_status` CHECK (status IN ('PLANNED', 'OPEN', 'CLOSED')),
  CONSTRAINT `ck_semester_age` CHECK (min_age >= 0 AND max_age >= min_age),
  CONSTRAINT `ck_semester_class_size` CHECK (max_class_size > 0),
  CONSTRAINT `ck_semester_pass_score` CHECK (subject_pass_score BETWEEN 0 AND 10 AND term_pass_score BETWEEN 0 AND 10),
  CONSTRAINT `ck_semester_score_scale` CHECK (score_scale BETWEEN 0 AND 2),
  CONSTRAINT `ck_semester_subject_formula` CHECK (subject_formula IN ('WEIGHTED_PER_SCORE', 'WEIGHTED_PER_TYPE'))
);

CREATE TABLE `class_term` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `semester_id` int NOT NULL,
  `grade_id` int NOT NULL,
  `name` varchar(255) NOT NULL
);

CREATE TABLE `student` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `name` varchar(255) NOT NULL,
  `gender` char(1) NOT NULL,
  `dob` date NOT NULL,
  `address` varchar(255) NOT NULL,
  `email` varchar(255) UNIQUE NOT NULL,
  `status` varchar(12) NOT NULL DEFAULT 'ACTIVE',
  `admitted_on` date NOT NULL,
  `deleted_at` datetime(6),
  CONSTRAINT `ck_student_gender` CHECK (gender IN ('F', 'M')),
  CONSTRAINT `ck_student_status` CHECK (status IN ('ACTIVE', 'INACTIVE')),
  CONSTRAINT `ck_student_admission_date` CHECK (admitted_on >= dob)
);

CREATE TABLE `class_detail` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `class_term_id` int NOT NULL,
  `student_id` int NOT NULL,
  `valid_from` datetime(6) NOT NULL,
  `valid_to` datetime(6),
  CONSTRAINT `ck_class_detail_period` CHECK (valid_to IS NULL OR valid_to > valid_from)
);

CREATE TABLE `global_config` (
  `config_key` varchar(64) PRIMARY KEY,
  `value` varchar(100) NOT NULL
);

CREATE TABLE `subject` (
  `id` varchar(255) PRIMARY KEY,
  `name` varchar(255) UNIQUE NOT NULL,
  `weight` decimal(8,3) NOT NULL DEFAULT 1,
  `is_active` boolean NOT NULL DEFAULT true,
  CONSTRAINT `ck_subject_weight` CHECK (weight > 0)
);

CREATE TABLE `semester_subject` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `semester_id` int NOT NULL,
  `subject_id` varchar(255) NOT NULL,
  `subject_name` varchar(255) NOT NULL,
  `weight` decimal(8,3) NOT NULL,
  CONSTRAINT `ck_semester_subject_weight` CHECK (weight > 0)
);

CREATE TABLE `score_type` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `name` varchar(100) UNIQUE NOT NULL,
  `weight` decimal(8,3) NOT NULL,
  `is_active` boolean NOT NULL DEFAULT true,
  CONSTRAINT `ck_score_type_weight` CHECK (weight > 0)
);

CREATE TABLE `score_sheet` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `class_term_id` int NOT NULL,
  `semester_subject_id` int NOT NULL,
  `score_type_id` int NOT NULL,
  `column_no` int NOT NULL,
  `assessed_on` date NOT NULL,
  `applied_type_name` varchar(100) NOT NULL,
  `applied_weight` decimal(8,3) NOT NULL,
  `locked_at` datetime(6),
  `locked_by_user_id` int,
  CONSTRAINT `ck_score_sheet_column` CHECK (column_no > 0),
  CONSTRAINT `ck_score_sheet_weight` CHECK (applied_weight > 0),
  CONSTRAINT `ck_score_sheet_lock` CHECK ((locked_at IS NULL AND locked_by_user_id IS NULL) OR (locked_at IS NOT NULL AND locked_by_user_id IS NOT NULL))
);

CREATE TABLE `score_entry` (
  `score_sheet_id` int NOT NULL,
  `student_id` int NOT NULL,
  `score` decimal(4,2) NOT NULL,
  `revision` int NOT NULL DEFAULT 1,
  CONSTRAINT `ck_score_entry_range` CHECK (score BETWEEN 0 AND 10),
  CONSTRAINT `ck_score_entry_revision` CHECK (revision > 0),
  PRIMARY KEY (`score_sheet_id`, `student_id`)
);

CREATE TABLE `app_user` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `role_id` int NOT NULL,
  `student_id` int UNIQUE,
  `display_name` varchar(255) NOT NULL,
  `username` varchar(100) UNIQUE NOT NULL,
  `password_hash` varchar(255) NOT NULL,
  `is_active` boolean NOT NULL DEFAULT true
);

CREATE TABLE `app_role` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `code` varchar(32) UNIQUE NOT NULL,
  `name` varchar(100) NOT NULL
);

CREATE TABLE `permission` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `code` varchar(64) UNIQUE NOT NULL,
  `name` varchar(150) NOT NULL
);

CREATE TABLE `role_permission` (
  `role_id` int NOT NULL,
  `permission_id` int NOT NULL,
  PRIMARY KEY (`role_id`, `permission_id`)
);

CREATE TABLE `teaching_assignment` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `teacher_user_id` int NOT NULL,
  `class_term_id` int NOT NULL,
  `semester_subject_id` int NOT NULL,
  `is_active` boolean NOT NULL DEFAULT true
);

CREATE TABLE `score_change_request` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `score_sheet_id` int NOT NULL,
  `student_id` int NOT NULL,
  `requested_by_user_id` int NOT NULL,
  `expected_revision` int NOT NULL,
  `proposed_score` decimal(4,2) NOT NULL,
  `reason` varchar(500) NOT NULL,
  `status` varchar(12) NOT NULL DEFAULT 'PENDING',
  `requested_at` datetime(6) NOT NULL,
  `reviewed_by_user_id` int,
  `reviewed_at` datetime(6),
  `review_note` varchar(500),
  CONSTRAINT `ck_score_request_range` CHECK (proposed_score BETWEEN 0 AND 10),
  CONSTRAINT `ck_score_request_revision` CHECK (expected_revision > 0),
  CONSTRAINT `ck_score_request_status` CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT `ck_score_request_review_actor` CHECK (reviewed_by_user_id IS NULL OR reviewed_by_user_id <> requested_by_user_id),
  CONSTRAINT `ck_score_request_review_state` CHECK ((status = 'PENDING' AND reviewed_by_user_id IS NULL AND reviewed_at IS NULL) OR (status IN ('APPROVED', 'REJECTED') AND reviewed_by_user_id IS NOT NULL AND reviewed_at IS NOT NULL))
);

CREATE TABLE `score_change_history` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `request_id` int UNIQUE NOT NULL,
  `old_score` decimal(4,2) NOT NULL,
  `new_score` decimal(4,2) NOT NULL,
  `applied_at` datetime(6) NOT NULL,
  CONSTRAINT `ck_score_history_values` CHECK (old_score BETWEEN 0 AND 10 AND new_score BETWEEN 0 AND 10 AND old_score <> new_score)
);

CREATE TABLE `report_publication` (
  `id` int PRIMARY KEY AUTO_INCREMENT,
  `semester_id` int NOT NULL,
  `class_term_id` int,
  `semester_subject_id` int,
  `previous_publication_id` int,
  `published_by_user_id` int NOT NULL,
  `as_of_at` datetime(6) NOT NULL,
  `published_at` datetime(6) NOT NULL,
  `result_payload` json NOT NULL
);

CREATE TABLE `report_publication_change` (
  `publication_id` int NOT NULL,
  `score_change_history_id` int NOT NULL,
  PRIMARY KEY (`publication_id`, `score_change_history_id`)
);

CREATE UNIQUE INDEX `semester_index_0` ON `semester` (`school_year_id`, `term`);

CREATE UNIQUE INDEX `class_term_index_1` ON `class_term` (`semester_id`, `name`);

CREATE INDEX `class_term_index_2` ON `class_term` (`semester_id`, `grade_id`);

CREATE INDEX `student_index_3` ON `student` (`admitted_on`);

CREATE UNIQUE INDEX `class_detail_index_4` ON `class_detail` (`student_id`, `valid_from`);

CREATE INDEX `class_detail_index_5` ON `class_detail` (`class_term_id`, `valid_from`, `valid_to`);

CREATE UNIQUE INDEX `semester_subject_index_6` ON `semester_subject` (`semester_id`, `subject_id`);

CREATE UNIQUE INDEX `semester_subject_index_7` ON `semester_subject` (`semester_id`, `subject_name`);

CREATE UNIQUE INDEX `score_sheet_index_8` ON `score_sheet` (`class_term_id`, `semester_subject_id`, `score_type_id`, `column_no`);

CREATE INDEX `score_sheet_index_9` ON `score_sheet` (`semester_subject_id`, `score_type_id`);

CREATE INDEX `score_entry_index_10` ON `score_entry` (`student_id`);

CREATE UNIQUE INDEX `teaching_assignment_index_11` ON `teaching_assignment` (`teacher_user_id`, `class_term_id`, `semester_subject_id`);

ALTER TABLE `school_year` COMMENT = 'Tối đa một năm hiện hành. Kiểm tra khi thay đổi năm hiện hành trong cùng giao dịch.';

ALTER TABLE `semester` COMMENT = '0 là học kỳ I, 1 là học kỳ II. Tạo đủ hai kỳ khi tạo năm học. Lịch học kỳ dùng để tra ngày tiếp nhận không được chồng lấn. Chép tham số áp dụng khi tạo kỳ. Học kỳ đã đóng được lưu để tra cứu.';

ALTER TABLE `class_term` COMMENT = 'Mỗi bản ghi là một lớp trong một học kỳ. Năm học lấy qua semester. Khi mở lớp cho kỳ khác, có thể sao chép danh mục lớp rồi dùng mã riêng của kỳ đích.';

ALTER TABLE `student` COMMENT = 'Hồ sơ lưu ngày tiếp nhận. Xác định học kỳ tiếp nhận theo ngày và lịch học kỳ. Chỉ đánh dấu xóa hồ sơ chưa có dữ liệu phân lớp hoặc điểm.';

ALTER TABLE `class_detail` COMMENT = 'Một lần phân lớp. Khoảng hiệu lực gồm valid_from và loại trừ valid_to. Khi valid_to trống, giới hạn tại đầu ngày sau ngày kết thúc kỳ. Tầng nghiệp vụ kiểm tra một học sinh chỉ có một lớp trong học kỳ và kiểm tra sĩ số trước khi ghi.';

ALTER TABLE `global_config` COMMENT = 'Mỗi tên tham số là một dòng, ví dụ maxTotal, minAge, maxAge, minScorePass, termPassScore, scoreScale và subjectFormula. Ứng dụng kiểm tra kiểu và miền của giá trị theo từng tên.';

ALTER TABLE `subject` COMMENT = 'Danh mục môn có mã, tên và hệ số mặc định. Ngừng dùng môn bằng is_active để giữ dữ liệu đã tham chiếu.';

ALTER TABLE `semester_subject` COMMENT = 'Danh sách môn được phép nhập điểm trong một kỳ. Hệ số và tên đã áp dụng dùng cho tra cứu, kể cả khi danh mục môn thay đổi.';

ALTER TABLE `score_type` COMMENT = 'Một danh mục loại kiểm tra dùng chung. Ví dụ 15 phút hệ số 1, một tiết hệ số 2. Tên và hệ số hiện hành được dùng khi tạo cột kiểm tra mới.';

ALTER TABLE `score_sheet` COMMENT = 'Phần chung cho một cột kiểm tra của một lớp và môn trong kỳ. Lớp và môn áp dụng phải thuộc cùng học kỳ. Loại kiểm tra lấy từ danh mục dùng chung. Khi tạo cột, lưu tên và hệ số hiện hành tại đây để lần đổi danh mục sau không làm thay đổi kết quả cũ. Khi chốt, ghi người chốt và thời điểm. Sau khi chốt, mọi thay đổi điểm phải qua đơn được duyệt.';

ALTER TABLE `score_entry` COMMENT = 'Mỗi dòng lưu một điểm của một học sinh. Kiểm tra học sinh có tên trong danh sách lớp vào ngày kiểm tra. Mỗi học sinh có tối đa một điểm trong một cột kiểm tra. Ô trống chưa có bản ghi, còn điểm 0 là giá trị hợp lệ. Tăng revision với mỗi lần sửa. Kiểm tra chốt điểm và sửa điểm trong cùng giao dịch để chống ghi đè.';

ALTER TABLE `app_user` COMMENT = 'Tài khoản dùng chung cho quản trị, giáo vụ, giáo viên và học sinh. Tài khoản học sinh phải gắn với đúng một hồ sơ student. Máy chủ kiểm tra nhóm quyền và phạm vi dữ liệu.';

ALTER TABLE `app_role` COMMENT = 'Bốn nhóm ban đầu: quản trị, giáo vụ, giáo viên, học sinh. Mỗi tài khoản thuộc đúng một nhóm.';

ALTER TABLE `permission` COMMENT = 'Mã quyền được ứng dụng thực thi, ví dụ score.write, score.lock, score.change.request, score.change.approve, report.publish và permission.manage.';

ALTER TABLE `role_permission` COMMENT = 'Có bản ghi nghĩa là nhóm được cấp quyền. Kiểm tra quyền và phạm vi dữ liệu ở máy chủ trên mỗi yêu cầu.';

ALTER TABLE `teaching_assignment` COMMENT = 'Tài khoản phải thuộc nhóm giáo viên. Lớp và môn phải cùng học kỳ. Quyền ghi điểm đòi hỏi phân công đang có hiệu lực và quyền chức năng tương ứng.';

ALTER TABLE `score_change_request` COMMENT = 'Đơn sửa một điểm đã chốt. Giáo viên gửi trong phạm vi phân công. Khi duyệt, khóa dòng điểm và so phiên bản để phát hiện điểm đã đổi. Cập nhật điểm, đơn và lịch sử trong cùng giao dịch.';

ALTER TABLE `score_change_history` COMMENT = 'Một dòng bất biến cho một đơn đã duyệt. Lý do, người gửi, người duyệt và thời điểm duyệt lấy từ đơn đã xử lý. Không xóa bản ghi đã duyệt hoặc lịch sử.';

ALTER TABLE `report_publication` COMMENT = 'Lưu bản báo cáo chính thức. Có môn là tổng kết môn, để trống môn là tổng kết học kỳ. Để trống lớp là toàn trường. Khi phát hành lại, trỏ đến bản trước cùng phạm vi và giữ nguyên dữ liệu bản trước.';

ALTER TABLE `report_publication_change` COMMENT = 'Nối bản báo cáo cập nhật với các lần sửa điểm ảnh hưởng tới bản đó. Kiểm tra phạm vi và ghi các liên kết khi phát hành bản báo cáo.';

ALTER TABLE `semester` ADD FOREIGN KEY (`school_year_id`) REFERENCES `school_year` (`id`) ON DELETE RESTRICT;

ALTER TABLE `class_term` ADD FOREIGN KEY (`semester_id`) REFERENCES `semester` (`id`) ON DELETE RESTRICT;

ALTER TABLE `class_term` ADD FOREIGN KEY (`grade_id`) REFERENCES `grade` (`id`) ON DELETE RESTRICT;

ALTER TABLE `class_detail` ADD FOREIGN KEY (`class_term_id`) REFERENCES `class_term` (`id`) ON DELETE RESTRICT;

ALTER TABLE `class_detail` ADD FOREIGN KEY (`student_id`) REFERENCES `student` (`id`) ON DELETE RESTRICT;

ALTER TABLE `semester_subject` ADD FOREIGN KEY (`semester_id`) REFERENCES `semester` (`id`) ON DELETE RESTRICT;

ALTER TABLE `semester_subject` ADD FOREIGN KEY (`subject_id`) REFERENCES `subject` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_sheet` ADD FOREIGN KEY (`class_term_id`) REFERENCES `class_term` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_sheet` ADD FOREIGN KEY (`semester_subject_id`) REFERENCES `semester_subject` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_sheet` ADD FOREIGN KEY (`score_type_id`) REFERENCES `score_type` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_entry` ADD FOREIGN KEY (`score_sheet_id`) REFERENCES `score_sheet` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_entry` ADD FOREIGN KEY (`student_id`) REFERENCES `student` (`id`) ON DELETE RESTRICT;

ALTER TABLE `app_user` ADD FOREIGN KEY (`student_id`) REFERENCES `student` (`id`) ON DELETE RESTRICT;

ALTER TABLE `app_user` ADD FOREIGN KEY (`role_id`) REFERENCES `app_role` (`id`) ON DELETE RESTRICT;

ALTER TABLE `role_permission` ADD FOREIGN KEY (`role_id`) REFERENCES `app_role` (`id`) ON DELETE RESTRICT;

ALTER TABLE `role_permission` ADD FOREIGN KEY (`permission_id`) REFERENCES `permission` (`id`) ON DELETE RESTRICT;

ALTER TABLE `teaching_assignment` ADD FOREIGN KEY (`teacher_user_id`) REFERENCES `app_user` (`id`) ON DELETE RESTRICT;

ALTER TABLE `teaching_assignment` ADD FOREIGN KEY (`class_term_id`) REFERENCES `class_term` (`id`) ON DELETE RESTRICT;

ALTER TABLE `teaching_assignment` ADD FOREIGN KEY (`semester_subject_id`) REFERENCES `semester_subject` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_sheet` ADD FOREIGN KEY (`locked_by_user_id`) REFERENCES `app_user` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_change_request` ADD FOREIGN KEY (`score_sheet_id`, `student_id`) REFERENCES `score_entry` (`score_sheet_id`, `student_id`) ON DELETE RESTRICT;

ALTER TABLE `score_change_request` ADD FOREIGN KEY (`requested_by_user_id`) REFERENCES `app_user` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_change_request` ADD FOREIGN KEY (`reviewed_by_user_id`) REFERENCES `app_user` (`id`) ON DELETE RESTRICT;

ALTER TABLE `score_change_history` ADD FOREIGN KEY (`request_id`) REFERENCES `score_change_request` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication` ADD FOREIGN KEY (`semester_id`) REFERENCES `semester` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication` ADD FOREIGN KEY (`class_term_id`) REFERENCES `class_term` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication` ADD FOREIGN KEY (`semester_subject_id`) REFERENCES `semester_subject` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication` ADD FOREIGN KEY (`previous_publication_id`) REFERENCES `report_publication` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication` ADD FOREIGN KEY (`published_by_user_id`) REFERENCES `app_user` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication_change` ADD FOREIGN KEY (`publication_id`) REFERENCES `report_publication` (`id`) ON DELETE RESTRICT;

ALTER TABLE `report_publication_change` ADD FOREIGN KEY (`score_change_history_id`) REFERENCES `score_change_history` (`id`) ON DELETE RESTRICT;
