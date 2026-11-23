# Quản lý học sinh

Ứng dụng quản lý hồ sơ, năm học, lớp, điểm và báo cáo. Giao diện React và Ant Design kết nối với Spring Boot và MySQL.

## Chạy trên máy

1. Mở Docker Desktop.
2. Sao chép `.env.example` thành `.env`. Dùng mật khẩu MySQL riêng và khóa JWT ngẫu nhiên dạng Base64 tối thiểu 32 byte.
3. Tại thư mục gốc, chạy `docker compose up -d --build`.
4. Mở [giao diện](http://localhost:5174). [Tài liệu API](http://localhost:8081/swagger-ui/index.html) nằm ở backend.

Docker Compose mặc định mở các cổng trên máy cục bộ và tạo dữ liệu mô phỏng. Khi dựng một môi trường triển khai mới, dùng `FLYWAY_LOCATIONS=classpath:db/migration` để khởi tạo CSDL không có dữ liệu demo. Mật khẩu của bốn tài khoản demo là `DemoQLHS!2026`.

| Tài khoản | Vai trò |
| --- | --- |
| `admin` | Quản trị tài khoản, nhóm quyền và quy định |
| `giaovu` | Quản lý hồ sơ, năm học, lớp, phân công, duyệt đơn và lập báo cáo |
| `giaovien` | Nhập, chốt và gửi đơn sửa điểm theo phân công |
| `hocsinh` | Xem hồ sơ và điểm đã chốt của mình |

## Kịch bản demo

1. Giáo vụ chọn học kỳ I năm học 2026–2027 và mở lớp 10A1. Danh sách đã có hai học sinh mẫu. Màn hình Lập danh sách lớp hỗ trợ nhập Excel và sao chép sang học kỳ khác.
2. Giáo viên mở điểm Toán của lớp được phân công. Có thể thêm cột điểm, nhập nháp và chốt khi đã nhập đủ. Để đổi điểm đã chốt, gửi đơn có lý do.
3. Giáo vụ duyệt đơn. Điểm mới và lịch sử xuất hiện trong bảng điểm. Học sinh thấy điểm đã chốt của mình.
4. Mở **Tổng kết môn (BM5.1)** hoặc **Tổng kết học kỳ (BM5.2)** để xem sĩ số, số đạt, tỷ lệ đạt và số học sinh chưa đủ điểm. Có thể phát hành khi đã đủ điểm chốt. Nếu phát hành lại sau khi duyệt sửa điểm, bản mới liên kết với các lần sửa có ảnh hưởng.

## CSDL

Flyway tạo 21 bảng từ migration trong `backend/src/main/resources/db/migration`. [DBML](docs/schema.dbml) mô tả các bảng và quan hệ. `score_type` là danh mục loại kiểm tra dùng chung. `semester_subject` xác định môn được nhập điểm theo kỳ. Một cột điểm lưu tên và hệ số lúc được tạo.

Dùng `docker compose down` để dừng. Volume MySQL giữ dữ liệu qua các lần chạy.
