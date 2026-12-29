# Chạy thử StudentAtlas với một lớp

[Quay lại hướng dẫn cài đặt](../README.md#cài-đặt-trên-máy)

Dùng **bản trên máy với cơ sở dữ liệu mới**. Ví dụ này tạo lớp 10A1, một học sinh, một giáo viên dạy Toán và một tài khoản giáo vụ. Bạn có thể kiểm tra việc xếp lớp, nhập điểm và xem kết quả mà không cần dữ liệu của trường.

## 1. Điền mẫu Excel

Đăng nhập bằng quản trị viên vừa tạo. Vào **Nhập dữ liệu tổng hợp → Tải mẫu Excel** hoặc lấy [mẫu trong kho mã](../frontend/public/downloads/mau-nhap-du-lieu-qlhs.xlsx). Lưu một bản riêng.

Mỗi mục dưới đây tương ứng với một trang tính. Sao chép nội dung trong từng khối và dán vào **ô A2** của trang tương ứng. Các cột được phân cách bằng tab. Giữ nguyên tên trang, hàng tiêu đề và trang Hướng dẫn. Nếu Excel dồn dữ liệu vào một cột, dùng **Data → Text to Columns → Delimited → Tab**.

### Năm học và học kỳ

Khai báo đủ hai kỳ của năm hiện hành. Học kỳ 1 đang mở để nhập điểm.

```text
2026-2027	1	2026-09-01	2027-01-10	Đang mở	Có
2026-2027	2	2027-01-11	2027-05-31	Dự kiến	Có
```

### Lớp

```text
2026-2027	1	10	10A1
```

### Môn áp dụng

```text
2026-2027	1	TOAN	Toán	1
```

### Học sinh

```text
MAU01	Học sinh A	Nữ	2010-04-12	2026-09-01	a@example.invalid	Địa chỉ mẫu	Đang hoạt động
```

### Xếp lớp

```text
2026-2027	1	10A1	MAU01
```

### Giáo viên

```text
GV01	Giáo viên Toán	toanmau01@qlhs.com	TOAN
```

### Tài khoản

Ba tên đăng nhập dưới đây chỉ dùng cho ví dụ. Dùng tên khác khi khởi tạo quản trị viên. Cột D chỉ điền cho học sinh.

```text
giaovumau01@qlhs.com	Giáo vụ A	Giáo vụ
toanmau01@qlhs.com	Giáo viên Toán	Giáo viên
hocsinhmau01@qlhs.com	Học sinh A	Học sinh	MAU01
```

### Phân công giảng dạy

```text
2026-2027	1	10A1	TOAN	GV01
```

## 2. Kiểm tra và nhập tệp

1. Lưu tệp dưới dạng `.xlsx` với dung lượng tối đa 2 MB. Trên màn hình **Nhập dữ liệu tổng hợp**, chọn tệp và bấm **Kiểm tra tệp**.
2. Xem các dòng dự kiến thêm. Khi tệp hợp lệ, chọn **Xác nhận nhập** và xác nhận trong hộp thoại.
3. Mở **Tài khoản**, đặt mật khẩu riêng và kích hoạt từng tài khoản mới. Tài khoản vừa nhập mặc định chưa hoạt động. Nếu cần thử vai trò Ban giám hiệu, tạo tài khoản đó ở màn hình này.
4. Đăng xuất trước khi chuyển sang vai trò khác.

## 3. Kiểm tra kết quả

Chọn **năm 2026-2027, học kỳ 1, lớp 10A1** khi màn hình yêu cầu. Các bước dưới đây dùng dữ liệu vừa nhập.

| Đăng nhập với vai trò | Thao tác | Kết quả mong đợi |
| --- | --- | --- |
| Giáo vụ | Mở **Danh sách lớp**, chọn **Xem học sinh** tại 10A1. | Sĩ số là 1. Học sinh A đã có MSHS do hệ thống cấp. |
| Giáo viên | Vào **Bảng điểm môn học**, chọn Toán. Bấm **Thêm cột điểm**, chọn Thường xuyên, cột 1, ngày 15/09/2026. Nhập 8, bấm **Lưu nháp** rồi **Chốt**. | Cột TX 1 đã chốt, điểm của học sinh A là 8. |
| Học sinh | Mở **Hồ sơ và điểm của tôi**, lọc theo năm và học kỳ. | Xem được điểm Toán vừa chốt của mình. |
| Giáo vụ | Mở **Báo cáo → Tổng kết môn học**, chọn Toán và lớp 10A1. | Báo cáo có lớp 10A1 với sĩ số 1. Một cột thường xuyên chưa đủ để minh họa kết quả cả năm. |

Để thử nhập điểm bằng Excel, giáo viên tạo thêm cột thường xuyên thứ hai, xuất bảng điểm rồi điền cột mới và nhập lại. Giữ nguyên MSHS do hệ thống cấp. Mã `MAU01` chỉ dùng để liên kết hồ sơ, lớp và tài khoản khi nhập tệp tổng hợp.

## Nếu chưa thấy kết quả

- **Lớp trống** — Kiểm tra trang Xếp lớp và học kỳ đang chọn. Ví dụ chỉ xếp lớp ở học kỳ 1.
- **Giáo viên không thấy môn Toán** — Đối chiếu mã `GV01`, mã `TOAN`, tên lớp và học kỳ trong trang Phân công giảng dạy. Tên và tên đăng nhập giáo viên phải khớp giữa hai trang Giáo viên và Tài khoản.
- **Học sinh chưa thấy điểm** — Kiểm tra mã nguồn ở trang Tài khoản và trạng thái chốt của cột điểm. Lưu nháp chưa công bố điểm cho học sinh.
- **Tệp báo trùng năm học** — Kiểm tra năm hiện hành và lịch hai học kỳ đang có. Không xóa dữ liệu đang sử dụng để chạy ví dụ.
