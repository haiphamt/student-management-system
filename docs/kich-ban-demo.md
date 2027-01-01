# Kịch bản demo StudentAtlas

Thời lượng gợi ý 10–12 phút. Trình diễn từ bản trên máy tại [localhost:5190](http://127.0.0.1:5190/auth/login) khi chạy bộ dữ liệu demo. Dùng HK1 2026–2027 cho quy trình đang diễn ra và năm 2025–2026 cho xét cuối năm. Đây là dữ liệu mẫu.

## 0:00–0:50 · Giới thiệu 5 vai trò

> Thưa cô, StudentAtlas quản lý một học sinh qua nhiều năm bằng cùng một mã học sinh. Hệ thống có năm vai trò mặc định. Nhóm em sẽ trình bày theo thứ tự sau.

| Vai trò | Công việc chính |
| --- | --- |
| **Quản trị viên** | Quản lý tài khoản, cấp mật khẩu ban đầu và cấu hình quyền theo vai trò. |
| **Giáo vụ** | Tiếp nhận hồ sơ, xếp lớp, phân công giáo viên, theo dõi tiến độ, duyệt đề nghị sửa điểm và lập báo cáo. |
| **Giáo viên** | Nhập điểm trong lớp và môn được giao. Giáo viên chủ nhiệm xem các môn của lớp mình, điểm danh và ghi nhận rèn luyện. |
| **Ban giám hiệu** | Theo dõi số liệu và xác nhận kết quả xét cuối năm. |
| **Học sinh** | Xem hồ sơ, lớp, giáo viên bộ môn, điểm đã công bố và phiếu kết quả của mình. |

Quyền GVCN phát sinh từ phân công. Hai tài khoản giáo viên trong phần demo vẫn thuộc cùng một vai trò.

## 0:50–2:00 · Quản trị viên

1. Mở **Tài khoản** và **Quyền theo vai trò**. Giới thiệu năm vai trò mặc định. Nếu cô yêu cầu tạo vai trò mới, tạo một vai trò minh họa có quyền đọc báo cáo. Vai trò này độc lập với phân công lớp và môn của giáo viên. Bấm **Xóa vai trò** khi vai trò tự tạo chưa được gán cho tài khoản.
2. Mở **Cấp tài khoản hàng loạt → Giáo viên → Từ Excel** và tải tệp `03 - Cap tai khoan giao vien - 7 dong.xlsx` để xem trước. Chỉ chọn cấp nếu đang trình diễn quy trình cấp thật trên bản mẫu.
3. Giải thích rằng file đầu vào chứa danh sách. Khi xác nhận cấp, hệ thống tạo mật khẩu tạm và xuất Excel bàn giao. Tài khoản đã hoạt động được bỏ qua. Học sinh dùng mật khẩu đó để vào màn đổi mật khẩu lần đầu.

## 2:00–4:30 · Giáo vụ

1. Mở **Công việc cần xử lý** và chọn **HK1 2026–2027**. Chỉ số hiển thị gồm học sinh chưa xếp lớp, lớp thiếu GVCN, lớp và môn thiếu phân công, bảng điểm chưa đủ. Bấm vào danh sách học sinh.
2. Trong **Học sinh chưa xếp lớp**, chọn một hồ sơ chưa xếp lớp và lớp đích còn chỗ, chọn đúng một em rồi xác nhận. Chỉ vị trí mã học sinh, sĩ số của lớp và số chỗ còn lại. Mở lại danh sách để thấy em vừa xếp đã biến mất. MSHS giữ nguyên.
3. Nếu demo nhập Excel, vào **Học sinh → Nhập hồ sơ học sinh từ Excel**. Tải tệp `01 - Hoc sinh - Co loi.xlsx` để chỉ vị trí báo lỗi rồi thay bằng `02 - Hoc sinh - 6 ho so hop le.xlsx`. Chỉ xác nhận tệp hợp lệ sau khi đã xem trước. Tiếp nhận tạo hồ sơ, xếp lớp là thao tác tiếp theo.
4. Quay lại **Công việc cần xử lý**, lọc **10DEMO → Toán**. Chỉ trạng thái **Thiếu cột bắt buộc** và dùng **Mở bảng điểm**. Nếu cô hỏi quy định ở đâu, mở **Quản lý năm học → Học kỳ và môn áp dụng → Kế hoạch cột điểm** của môn Toán.
5. Trong **Tra cứu học sinh**, tìm mã `HS000186`, bấm vào họ tên rồi chuyển giữa 11A1 năm 2026–2027 và 10A1 năm 2025–2026. Đối chiếu giáo viên chủ nhiệm, sĩ số, điểm thành phần, trung bình, điểm danh và rèn luyện.
6. Vào **Phân công giảng dạy**, chọn học kỳ và lớp. Mỗi dòng là một môn của lớp. Muốn thay giáo viên, dừng người cũ rồi chọn người mới. Nếu thấy cảnh báo trùng, cần đối chiếu phân công trước khi dừng.
7. Trong **Quản lý năm học → Sửa năm học**, chỉ bốn mốc lịch học. Hai học kỳ phải nối tiếp theo thứ tự, không được chồng lấn. Lịch đã kết thúc được bảo vệ.

## 4:30–7:15 · Giáo viên

1. Đăng nhập tài khoản **giáo viên bộ môn demo**. Chỉ mục **Điểm số** và việc menu **Công tác chủ nhiệm** không xuất hiện. Mở Toán của **10DEMO**. Bảng có cột bắt buộc còn thiếu. Nếu cô yêu cầu thao tác, thêm **Thường xuyên lần 2**, nhập điểm, rồi lưu nháp. Cùng loại kiểm tra có nhiều lần, mỗi lần có số thứ tự.
2. Chọn **Cách tính và chọn điểm cao nhất**, chọn **Thường xuyên**, đặt 4 lần, hệ số 1, lấy 2 điểm cao nhất. Nếu nhập 6, 9, 0, 8 thì lấy 9 và 8. Nếu học sinh khác đạt 9, 0 và thiếu hai lần còn lại, lấy 9 và 0. Điểm thiếu hiển thị bằng dấu gạch. Chỉ có một điểm thì chưa tính trung bình. Dấu ✓ chỉ các điểm đã chọn sau khi lưu. Với giữa kỳ 7 hệ số 2 và cuối kỳ 8 hệ số 3, ví dụ đầu cho (9 + 8 + 7 × 2 + 8 × 3) / 7 ≈ 7,9. Có thể chọn **Loại kiểm tra riêng**, đặt tên **Một tiết**, tạo hai lần. Khi đã công bố, sửa điểm qua **Đề nghị sửa điểm**.
3. Đổi sang **giáo viên chủ nhiệm demo**. Mở **Công tác chủ nhiệm → 10A1 → Bảng điểm lớp**, sau đó chuyển sang **Điểm danh**, **Rèn luyện** và **Môn đánh giá bằng nhận xét**. Chỉ một môn cô được nhập và một môn chỉ xem tổng quan.
4. Nếu cô hỏi hồ sơ giáo viên, Giáo vụ mở **Phân công giảng dạy → Mở hồ sơ giáo viên** để lọc các lớp chủ nhiệm và môn dạy theo học kỳ.

## 7:15–9:30 · Ban giám hiệu

1. Mở **Tổng kết môn học**, chọn **HK1 2026–2027 → Toán → 10DEMO**. Bấm vào **Học sinh thiếu điểm** để chỉ tên môn và lần kiểm tra. Nếu đã nhập đủ ở bước trước, mở báo cáo trước khi sửa hoặc dùng một lớp khác còn thiếu đã thấy trên màn tiến độ.
2. Mở **Tổng kết học kỳ → 10A1**, bấm vào sĩ số hoặc số đạt. Dữ liệu mẫu trước khi thêm hồ sơ có 39 em, 32 đạt, 7 chưa đạt và không có em thiếu điểm ở lớp này. Chọn **Xếp hạng lớp**. Điểm bằng nhau thì đồng hạng. Học sinh thiếu điểm chưa được xếp hạng. Cho cô xem bộ lọc lớp, khối, toàn trường và nút xuất Excel.
3. Sang **Đánh giá và xét cuối năm → 2025–2026 → 10A1**. Chỉ 39 kết quả đã xác nhận, rồi mở tab **Kết quả xét lên lớp**. Cột xếp loại quy đổi dùng Xuất sắc, Giỏi, Khá, Trung bình và Yếu để trình bày. Danh hiệu dựa vào kết quả xét thực tế. Học sinh chưa đủ dữ liệu hiển thị Chờ kết quả.
4. Giáo vụ chọn **Sao chép sang HK2** để chuyển danh sách cùng khối trong năm. Sau khi có kết quả xét cuối năm, dùng **Xếp lớp năm sau**. Ví dụ, một học sinh lớp 10A2 được lên lớp có thể vào 11A1 nếu còn chỗ. Lớp cùng số chỉ là gợi ý. Kiểm tra trước khi xác nhận. **Gỡ khỏi lớp** chỉ dùng để sửa nhầm phân lớp khi chưa có điểm, điểm danh hoặc đánh giá.

## 9:30–11:00 · Học sinh

1. Đăng nhập tài khoản **học sinh xem điểm demo** bằng mật khẩu tạm. Trang yêu cầu **Đổi mật khẩu** trước khi vào hệ thống. Đặt mật khẩu mới ngay trong buổi demo và dùng mật khẩu đó cho những lần sau.
2. Mở **Hồ sơ và điểm của tôi**. Chỉ mã học sinh, lớp, sĩ số, GVCN nếu đã phân công, giáo viên từng môn và điểm đã công bố. Mở **Phiếu kết quả học tập** nếu cô muốn xem bố cục in hoặc lưu PDF.
3. Kết lại rằng nghiệp vụ đi từ hồ sơ, xếp lớp, phân công, nhập và công bố điểm đến báo cáo và tra cứu cá nhân.

## Trả lời ngắn nếu cô hỏi thêm

- **Hai học sinh trùng tên?** Tra cứu theo MSHS và đối chiếu ngày sinh. Tên đăng nhập cũng phải duy nhất.
- **Đổi ngưỡng từ 5 lên 6?** Mở xem trước tác động trong cấu hình học kỳ. Số liệu của bản báo cáo đã phát hành được lưu riêng.
- **Tỷ lệ đạt tính trên bao nhiêu học sinh?** Số đạt chia sĩ số sau khi trừ các trường hợp được miễn trong phạm vi. BM5 dùng 0 cho phần thiếu trong phép tính và vẫn gắn nhãn thiếu để truy ra từng em.
- **Có thể nhập nhiều cột cùng loại không?** Có. Giáo viên chọn loại kiểm tra và số lần. Bảng điểm báo thiếu cột theo kế hoạch, đồng thời phân biệt với cột đã tạo nhưng còn ô trống.
- **Vì sao học sinh mới chưa có điểm?** Hồ sơ, xếp lớp và điểm là các bước riêng. Cột kiểm tra trước ngày em thuộc lớp không được áp dụng cho em.
- **Kỳ trước có sửa được không?** Kỳ đã đóng giữ cấu hình. Việc sửa điểm đi qua đề nghị và quyền duyệt, có lịch sử.

## Chuẩn bị trước khi chia sẻ màn hình

- Mở trước trang đăng nhập bản trên máy và chuẩn bị thông tin đăng nhập trong file riêng.
- Giữ tài khoản học sinh xem điểm demo ở trạng thái yêu cầu đổi mật khẩu cho đến lúc trình bày. Có thể dùng tài khoản kiểm tra của bộ dữ liệu để xem trước phần hồ sơ.
- Mở sẵn thư mục Excel demo. Thứ tự upload thường dùng là tệp hồ sơ có lỗi, tệp hồ sơ hợp lệ, và tệp danh sách giáo viên khi demo cấp tài khoản.
- Giữ HK1 2026–2027 mở để thao tác. Dùng 2025–2026 khi cần trình diễn kết quả cả năm đã xác nhận.
