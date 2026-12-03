# Quản lý học sinh

Ứng dụng quản lý hồ sơ, năm học, lớp, điểm và báo cáo. Giao diện React và Ant Design kết nối với Spring Boot và MySQL.

## Chạy trên máy

1. Mở Docker Desktop.
2. Sao chép `.env.example` thành `.env`. Dùng mật khẩu MySQL riêng và khóa JWT ngẫu nhiên dạng Base64 tối thiểu 32 byte.
3. Khi khởi tạo CSDL mới, đặt `BOOTSTRAP_ADMIN_USERNAME` theo định dạng `@qlhs.com`, `BOOTSTRAP_ADMIN_NAME` và `BOOTSTRAP_ADMIN_PASSWORD` trong `.env`. Mật khẩu cần ít nhất 12 ký tự và tối đa 72 byte.
4. Tại thư mục gốc, chạy `docker compose up -d --build`.
5. Mở [giao diện](http://localhost:5174). [Tài liệu API](http://localhost:8081/swagger-ui/index.html) nằm ở backend.

Khởi tạo mặc định tạo cấu trúc CSDL, danh mục và các vai trò. Sau khi đăng nhập bằng tài khoản quản trị đầu tiên, xóa ba giá trị khởi tạo khỏi `.env` rồi chạy `docker compose up -d backend` để bỏ chúng khỏi cấu hình container.

## Nhập dữ liệu Excel

Giáo vụ dùng **Học sinh → Nhập hồ sơ học sinh từ Excel** để tiếp nhận học sinh mới. Mẫu tiếp nhận chỉ cần dữ liệu hồ sơ. Hệ thống cấp mã dạng `HS000001` sau khi lưu.

1. Đăng nhập bằng tài khoản quản trị và mở **Nhập dữ liệu tổng hợp** khi cần chuyển dữ liệu cũ.
2. Chọn tệp `.xlsx`. Tệp gồm các trang **Năm học và học kỳ**, **Lớp**, **Môn áp dụng**, **Học sinh**, **Xếp lớp**, **Giáo viên**, **Tài khoản** và **Phân công giảng dạy**. Trang hướng dẫn là tùy chọn.
3. Xem trước kết quả, sửa các lỗi theo trang và dòng, rồi xác nhận nhập. Dùng cùng mã học sinh nguồn ở các trang Học sinh, Xếp lớp và Tài khoản để liên kết dữ liệu cũ.
4. Dùng tên đăng nhập `@qlhs.com` ở trang **Tài khoản** và **Giáo viên**. Phần trước `@` dùng chữ không dấu và chữ số. Giao diện gợi ý bằng tên, họ và chữ cái đầu của tên đệm. Khi trùng, thêm số trước `@`.
5. Tại **Quản trị → Tài khoản**, đặt mật khẩu riêng và bật trạng thái hoạt động cho từng tài khoản mới.

## Sử dụng

1. Mở **Danh sách lớp** để xem sĩ số theo năm học và học kỳ, hoặc **Danh sách học sinh** để xem hồ sơ. Màn hình **Lập danh sách lớp** hỗ trợ nhập Excel theo mã học sinh đã có và sao chép danh sách sang học kỳ khác.
2. Giáo viên mở điểm Toán của lớp được phân công. Có thể thêm cột điểm, nhập nháp và chốt khi đã nhập đủ. Để đổi điểm đã chốt, gửi đơn có lý do.
3. Giáo vụ duyệt đơn. Điểm mới và lịch sử xuất hiện trong bảng điểm. Học sinh thấy điểm đã chốt của mình.
4. Mở **Tổng kết môn (BM5.1)** hoặc **Tổng kết học kỳ (BM5.2)** để xem sĩ số, số đạt, tỷ lệ đạt và số học sinh chưa đủ điểm. Có thể phát hành khi đã đủ điểm chốt. Nếu phát hành lại sau khi duyệt sửa điểm, bản mới liên kết với các lần sửa có ảnh hưởng.

## CSDL

Flyway tạo 21 bảng từ migration trong `backend/src/main/resources/db/migration`. [DBML](docs/schema.dbml) mô tả các bảng và quan hệ. `score_type` là danh mục loại kiểm tra dùng chung. `semester_subject` xác định môn được nhập điểm theo kỳ. Một cột điểm lưu tên và hệ số lúc được tạo.

Dùng `docker compose down` để dừng. Volume `mysql-operational-data` giữ dữ liệu qua các lần chạy. Tệp Excel chứa hồ sơ và thông tin đăng nhập cục bộ được lưu ngoài kho mã nguồn.
