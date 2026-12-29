# StudentAtlas · Quản lý học sinh THPT

[**Mở StudentAtlas**](https://studentatlas-web.vercel.app) · [Cài đặt](#cài-đặt-trên-máy) · [Chạy thử với một lớp](docs/chay-thu.md) · [Ảnh giao diện](#giao-diện) · [GitHub Actions](https://github.com/haiphamt/student-management-system/actions/workflows/ci.yml)

StudentAtlas theo dõi một học sinh qua nhiều năm học bằng cùng một mã học sinh (MSHS). Giáo vụ tiếp nhận hồ sơ và xếp lớp, giáo viên nhập điểm, ban giám hiệu xét kết quả cuối năm. Học sinh có thể tra cứu điểm đã chốt và in phiếu kết quả của mình.

**Nếu bạn mới cài đặt**, hãy tạo quản trị viên đầu tiên rồi làm theo [hướng dẫn chạy thử](docs/chay-thu.md). Bản cài trên máy dùng cơ sở dữ liệu riêng. Tài khoản, danh sách lớp và điểm trên bản trực tuyến không tự đồng bộ về máy.

## Chức năng theo vai trò

| Vai trò mặc định | Công việc trên hệ thống |
| --- | --- |
| **Quản trị** | Tạo và kích hoạt tài khoản, cấp tài khoản học sinh hàng loạt, phân quyền, nhập dữ liệu tổng hợp. Cấu hình tuổi tiếp nhận, sĩ số, môn học, loại kiểm tra và ngưỡng đạt. |
| **Giáo vụ** | Quản lý năm học, học kỳ và lớp. Tiếp nhận, sửa, tra cứu hồ sơ, lọc theo giới tính, năm sinh, sắp xếp theo tên và xuất Excel. Xếp lớp, phân công giáo viên, theo dõi chủ nhiệm, duyệt đề nghị sửa điểm, phát hành báo cáo và xếp lớp năm sau. |
| **Giáo viên** | Xem danh sách lớp và phân công. Nhập, xuất, chốt điểm và gửi đề nghị sửa hoặc bổ sung điểm theo phân công. Giáo viên chủ nhiệm điểm danh và đánh giá rèn luyện cho lớp phụ trách. |
| **Ban giám hiệu** | Xem báo cáo môn, học kỳ, năm học và phiếu kết quả. Theo dõi công tác chủ nhiệm, xem xét và xác nhận kết quả cuối năm. |
| **Học sinh** | Xem hồ sơ và điểm cá nhân theo năm học, học kỳ. Mở phiếu kết quả để in hoặc lưu PDF. |

Quản trị viên có thể điều chỉnh quyền tại **Quyền theo vai trò**. Máy chủ kiểm tra cả quyền thực hiện thao tác và phạm vi dữ liệu được phép truy cập.

## Kiến trúc

![Trên máy, Nginx chuyển yêu cầu đến Spring Boot. Trực tuyến, Vercel chuyển yêu cầu đến Spring Boot trên Railway. Hai môi trường dùng MySQL riêng.](docs/images/architecture.svg)

- [Giao diện](frontend) dùng React, TypeScript, Vite và Ant Design. [Nginx](frontend/nginx.conf) và [Vercel](frontend/vercel.json) chuyển các yêu cầu `/v1/` đến API tương ứng.
- [API](backend) dùng Spring Boot và Java 17. Flyway cập nhật MySQL 8.4 theo [các migration](backend/src/main/resources/db/migration). [Sơ đồ DBML](docs/schema.dbml) mô tả các bảng nền tảng.
- [Docker Compose](compose.yaml) chạy ba dịch vụ trên máy. Các cổng mặc định là `5174` cho web, `8081` cho API và `3307` cho MySQL.

## Cài đặt trên máy

### 1. Chuẩn bị mã nguồn

Cài Git và Docker Desktop có Docker Compose. Mở Docker Desktop, đợi Docker Engine chạy rồi thực hiện các lệnh sau trong PowerShell. Nếu đã có mã nguồn, mở thư mục chứa `compose.yaml` và bỏ qua hai lệnh đầu.

```powershell
git clone https://github.com/haiphamt/student-management-system.git
Set-Location student-management-system
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

### 2. Tạo cấu hình riêng

Mở `.env` vừa sao chép từ [mẫu cấu hình](.env.example). Thay các giá trị mẫu trước lần chạy đầu tiên.

| Biến | Giá trị cần đặt |
| --- | --- |
| `MYSQL_ROOT_PASSWORD`, `MYSQL_PASSWORD` | Hai mật khẩu khác nhau cho quản trị MySQL và ứng dụng. |
| `JWT_SECRET` | Khóa ngẫu nhiên ít nhất 32 byte, mã hóa Base64. |
| `BOOTSTRAP_ADMIN_USERNAME` | Tên đăng nhập quản trị đầu tiên, gồm chữ cái không dấu hoặc chữ số, kết thúc bằng `@qlhs.com`. |
| `BOOTSTRAP_ADMIN_NAME` | Họ tên hiển thị của quản trị viên. |
| `BOOTSTRAP_ADMIN_PASSWORD` | Mật khẩu riêng, tối thiểu 12 ký tự và tối đa 72 byte. |

Có thể tạo giá trị cho `JWT_SECRET` bằng PowerShell rồi chép kết quả vào `.env`.

```powershell
$key = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($key)
$rng.Dispose()
[Convert]::ToBase64String($key)
```

### 3. Khởi động và đăng nhập

```powershell
docker compose up -d --build
docker compose ps
```

Mở [web trên máy](http://localhost:5174) và đăng nhập bằng tài khoản vừa cấu hình. Xem [Swagger UI](http://localhost:8081/swagger-ui/index.html) để tra cứu API. Nếu web chưa kết nối được, xem nhật ký bằng `docker compose logs --tail=80 backend`.

Sau lần đăng nhập đầu tiên, xóa giá trị của ba biến `BOOTSTRAP_ADMIN_*` trong `.env` và chạy `docker compose up -d backend`. Tài khoản đã được lưu trong MySQL. Thay các biến khởi tạo sẽ không đặt lại mật khẩu khi đã có quản trị viên hoạt động.

**Bước tiếp theo** — [Nhập thử lớp 10A1, phân công môn Toán và xem điểm bằng tài khoản học sinh](docs/chay-thu.md).

Dùng `docker compose down` để dừng và `docker compose up -d` để chạy lại. Dữ liệu nằm trong volume `mysql-operational-data`. Tránh dùng `down -v` nếu cần giữ dữ liệu.

## Hướng dẫn nghiệp vụ

### Nhập hồ sơ và xếp lớp

| Nhu cầu | Màn hình | Kết quả |
| --- | --- | --- |
| Chuyển dữ liệu từ hệ thống cũ | Quản trị → **Nhập dữ liệu tổng hợp** | Liên kết năm học, lớp, môn, học sinh, tài khoản và phân công theo [mẫu Excel](frontend/public/downloads/mau-nhap-du-lieu-qlhs.xlsx). |
| Tiếp nhận học sinh mới | Giáo vụ → **Học sinh → Nhập hồ sơ học sinh từ Excel** | Tạo hồ sơ và cấp MSHS. Ngày tiếp nhận phải thuộc học kỳ đang mở. |
| Xếp học sinh đã có mã vào lớp | Giáo vụ → **Lớp học → Lập danh sách lớp → Xếp nhiều lớp từ Excel** | Xếp theo MSHS cho học kỳ đã chọn. Có thể sao chép danh sách sang học kỳ khác. |

**Đã nhập hồ sơ nhưng lọc theo lớp vẫn trống?** Kiểm tra năm học, học kỳ và danh sách xếp lớp. Tệp tiếp nhận chỉ tạo hồ sơ. Học sinh chỉ xuất hiện khi lọc theo lớp sau khi có lần xếp lớp hợp lệ trong học kỳ đó.

### Nhập, chốt và sửa điểm

1. Giáo viên mở **Bảng điểm môn học**, chọn học kỳ, lớp và môn được phân công. Tạo cột kiểm tra và nhập trực tiếp hoặc chọn **Xuất Excel**.
2. Với Excel, giữ nguyên MSHS, tiêu đề cột và trang **Phạm vi**. Nhập điểm từ 0 đến 10 với tối đa hai chữ số thập phân. Ô trống giữ nguyên điểm hiện có.
3. Chọn **Nhập Excel** trên đúng bảng điểm. Xem trước, sửa lỗi theo dòng và ô rồi xác nhận. Chốt cột khi đã đủ điểm cho học sinh thuộc lớp tại ngày kiểm tra.
4. Khi cột đã chốt hoặc đã hết hạn nhập, giáo viên gửi đề nghị sửa hoặc bổ sung kèm lý do. Sau khi giáo vụ duyệt, bảng điểm và lịch sử sửa điểm được cập nhật.

Với **Giáo dục thể chất**, vào **Công tác chủ nhiệm → Môn đánh giá bằng nhận xét** để ghi Đạt, Chưa đạt hoặc Miễn theo từng trường hợp.

### Báo cáo và xét cuối năm

- **Tổng kết môn học (BM5.1)** và **Tổng kết học kỳ (BM5.2)** hiển thị sĩ số, số đạt, tỷ lệ đạt và số học sinh thiếu điểm theo lớp. Giáo vụ có thể phát hành báo cáo sau khi đóng nhập điểm. Bản phát hành lại liên kết với các lần sửa điểm có ảnh hưởng.
- **Tổng kết năm học** cho biết mức độ đầy đủ của dữ liệu hai học kỳ, điểm trung bình theo môn và thống kê kết quả đã xác nhận theo lớp hoặc khối.
- **Đánh giá và xét cuối năm** tách phần **Theo kết quả học tập** khỏi **Xét lên lớp và xác nhận**. Ban giám hiệu xác nhận kết quả. Giáo vụ dùng **Xếp lớp năm sau** để xem và điều chỉnh lớp đích trước khi lưu.
- **Phiếu kết quả học tập** hỗ trợ in hoặc lưu PDF. Học sinh mở **Hồ sơ và điểm của tôi → Xem phiếu kết quả học tập**.

## Giao diện

Chọn ảnh để xem kích thước gốc. Các số liệu trong ảnh minh họa một học kỳ đã nhập dữ liệu.

| Phân quyền giáo vụ | Sĩ số theo lớp | Tổng kết môn Toán |
| :---: | :---: | :---: |
| [![Quyền theo vai trò](docs/images/roles.png)](docs/images/roles.png) | [![Danh sách 14 lớp](docs/images/classes.png)](docs/images/classes.png) | [![Số đạt và số thiếu điểm từng lớp](docs/images/subject-report.png)](docs/images/subject-report.png) |

## Kiểm tra và triển khai

[GitHub Actions](.github/workflows/ci.yml) kiểm tra các lần push và pull request vào `main`. Quy trình chạy ESLint, dựng hai ảnh Docker, chạy kiểm thử Java và khởi động MySQL trên volume tạm. Các bước tiếp theo kiểm tra trang đăng nhập, yêu cầu chưa xác thực, đăng nhập quản trị và truy vấn danh sách tài khoản.

Để kiểm tra trên máy, cần Bash, Docker Compose, Node.js 22, OpenSSL và các cổng trống `23307`, `28081`, `25174`.

```bash
(cd frontend && npm ci && npm run lint)
bash scripts/verify-stack.sh
```

<details>
<summary>Cấu hình triển khai lên Railway và Vercel</summary>

- **Railway** dùng thư mục `/backend`, Dockerfile, cổng `8081` và đường dẫn kiểm tra `/health`. Tạo MySQL 8.4 với volume tại `/var/lib/mysql` và chỉ cho phép kết nối nội bộ. Đặt `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` và `CORS_ORIGINS` trên dịch vụ backend. Chỉ dùng `BOOTSTRAP_ADMIN_*` khi tạo quản trị viên đầu tiên.
- **Vercel** dùng thư mục `frontend`, Node.js 22 và Vite. Khi đổi địa chỉ API, cập nhật [quy tắc chuyển tiếp](frontend/vercel.json) và [đường dẫn kiểm tra API](scripts/deploy-api.sh).
- **GitHub Actions** chỉ triển khai sau khi kiểm tra thành công trên `main`. Với API, đặt biến kho mã `DEPLOY_API=true` và secret `RAILWAY_TOKEN` giới hạn cho môi trường production của dự án. Với web, đặt `DEPLOY_WEB=true` và secret `VERCEL_TOKEN`. Khi cả hai được bật, web chờ API vượt qua kiểm tra sức khỏe. Nếu dùng tích hợp Git của Vercel, tắt bước triển khai web từ Actions để tránh chạy hai lần.
- **Khi triển khai sang dự án khác**, thay ID dự án, ID nhóm và URL kiểm tra web trong [workflow](.github/workflows/ci.yml). Kiểm tra cả đích triển khai trong [script Railway](scripts/deploy-api.sh).

</details>

Giữ tệp `.env`, mật khẩu, danh sách học sinh và bảng điểm cá nhân ngoài Git. Sao lưu cơ sở dữ liệu trước khi thay đổi cấu trúc hoặc nhập dữ liệu hàng loạt.
