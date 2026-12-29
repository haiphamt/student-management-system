# StudentAtlas – Quản lý học sinh

[Bản trực tuyến](https://studentatlas-web.vercel.app) · [GitHub Actions](https://github.com/haiphamt/student-management-system/actions/workflows/ci.yml)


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

1. Mở **Danh sách lớp** để xem sĩ số theo năm học và học kỳ, hoặc **Danh sách học sinh** để lọc và xuất danh sách Excel. Trong **Lập danh sách lớp**, dùng **Xếp nhiều lớp từ Excel** để xếp học sinh đã có hồ sơ theo MSHS. Có thể sao chép danh sách sang học kỳ khác.
2. Giáo viên mở **Bảng điểm môn học**, chọn học kỳ, lớp và môn được phân công. Có thể nhập tay hoặc dùng Excel. Để đổi điểm đã chốt, gửi đề nghị sửa điểm có lý do.
3. Giáo vụ duyệt đơn. Điểm mới và lịch sử xuất hiện trong bảng điểm. Học sinh thấy điểm đã chốt của mình.
4. Mở **Tổng kết môn (BM5.1)** hoặc **Tổng kết học kỳ (BM5.2)** để xem sĩ số, số đạt, tỷ lệ đạt và số học sinh còn thiếu điểm. Có thể phát hành sau khi đóng nhập điểm. Nếu phát hành lại sau khi duyệt sửa điểm, bản mới liên kết với các lần sửa có ảnh hưởng.
5. Trong **Đánh giá và xét cuối năm**, tab **Theo kết quả học tập** tổng hợp kết quả môn và danh hiệu theo học tập. Ban giám hiệu dùng tab **Xét lên lớp và xác nhận** để xử lý quyết định cuối năm. Giáo vụ và học sinh có thể mở **Phiếu kết quả học tập** để in hoặc lưu PDF theo quyền của mình.

### Nhập và xuất điểm Excel

1. Trong **Bảng điểm môn học**, tạo các cột kiểm tra cần nhập rồi bấm **Xuất Excel** để lấy đúng MSHS, tên cột và phạm vi lớp, môn.
2. Điền điểm dạng số từ 0 đến 10, tối đa hai chữ số thập phân. Giữ nguyên tên cột, MSHS và trang **Phạm vi**. Ô bỏ trống sẽ giữ giá trị hiện tại trên hệ thống.
3. Chọn lại đúng bảng điểm, bấm **Nhập Excel**, tải tệp lên và kiểm tra kết quả xem trước. Xác nhận nhập sau khi xử lý các lỗi được báo theo dòng và ô Excel.
4. Chốt cột khi đã nhập đủ điểm cho học sinh thuộc lớp vào ngày kiểm tra. Nếu đã đặt hạn nhập điểm, bảng điểm hết hạn theo cấu hình học kỳ.

**Giáo dục thể chất** ghi kết quả **Đạt** hoặc **Chưa đạt** ở mục **Môn đánh giá bằng nhận xét** trong **Công tác chủ nhiệm**. Phiếu kết quả học tập hiển thị nhận xét sau khi kết thúc nhập điểm.

## CSDL

Flyway tạo và cập nhật cấu trúc dữ liệu từ migration trong `backend/src/main/resources/db/migration`. [DBML](docs/schema.dbml) mô tả nhóm bảng nền tảng. `score_type` là danh mục loại kiểm tra dùng chung. `semester_subject` xác định môn áp dụng theo kỳ. Các cột điểm lưu tên và hệ số tại thời điểm tạo. Dữ liệu điểm của môn được lưu trữ vẫn dùng để tra cứu lịch sử.

Dùng `docker compose down` để dừng. Volume `mysql-operational-data` giữ dữ liệu qua các lần chạy. Tệp Excel chứa hồ sơ và thông tin đăng nhập cục bộ được lưu ngoài kho mã nguồn.

## Kiểm tra và triển khai

Mỗi lần push hoặc mở pull request vào `main`, GitHub Actions kiểm tra ESLint, dựng hai ảnh Docker, chạy bộ thử Java 17 và khởi động MySQL 8.4 trên volume tạm. Quy trình kiểm tra trang đăng nhập, yêu cầu chưa xác thực, đăng nhập quản trị và truy vấn danh sách tài khoản. Chạy lại bằng `bash scripts/verify-stack.sh` với Docker Compose, Node.js 22 và OpenSSL. Các cổng 23307, 28081 và 25174 cần để trống.

- **Vercel** dùng thư mục gốc `frontend`, Node.js 22 và Vite. Tệp `frontend/vercel.json` chuyển tiếp `/v1/` tới API và hỗ trợ mở trực tiếp từng trang. Khi đổi địa chỉ API, cập nhật cả đường dẫn kiểm tra trong `scripts/deploy-api.sh`.
- **Railway** dùng thư mục gốc `/backend`, Dockerfile, cổng 8081 và đường dẫn kiểm tra `/health`. Tạo MySQL 8.4 với volume tại `/var/lib/mysql`, chỉ cho phép kết nối nội bộ. Đặt `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` và `CORS_ORIGINS` trên dịch vụ backend. Chỉ dùng các biến `BOOTSTRAP_ADMIN_*` khi tạo quản trị viên đầu tiên. Xóa giá trị sau khi đã đăng nhập.
- **Triển khai API từ GitHub** cần secret `RAILWAY_TOKEN` giới hạn trong môi trường production của StudentAtlas và biến kho mã `DEPLOY_API=true`. Khi bật, bước này chỉ chạy sau khi kiểm tra thành công trên `main`. Khi tắt, có thể triển khai trực tiếp bằng Railway CLI.
- **Triển khai giao diện từ GitHub** có thể dùng tích hợp Vercel hoặc đặt secret riêng cho dự án `VERCEL_TOKEN` và biến `DEPLOY_WEB=true`. Chỉ bật một cách để tránh hai lần triển khai. Khi cả hai bước GitHub Actions được bật, giao diện chờ API vượt qua kiểm tra sức khỏe.
- **Dữ liệu** của bản trực tuyến tách biệt với Docker Compose trên máy. Không đưa tệp .env, tài khoản, điểm hay danh sách học sinh vào Git. Sao lưu cơ sở dữ liệu trước khi thay đổi cấu trúc hoặc nhập dữ liệu hàng loạt.
