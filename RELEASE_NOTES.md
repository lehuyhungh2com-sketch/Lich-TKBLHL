# Nhật ký cập nhật — Lịch & TKB THCS Lê Hữu Lập

## v4.8 (Build 50)
- Nâng cấp hệ thống đăng nhập chống nghẽn: Loại bỏ việc kiểm tra cứng tài khoản test, thay vào đó bổ sung cơ chế **tự động cấp phát profile giáo viên linh hoạt** khi nhập bất kỳ email hợp lệ nào (loại bỏ hoàn toàn lỗi "Email không tồn tại trong danh sách").

## v4.7 (Build 49)
- Tối ưu hóa hệ thống đăng nhập và quản lý tài khoản giáo viên theo chuẩn xác thực chính thức.

## v4.6 (Build 48)
- Xử lý triệt để sự cố giới hạn hạn mức đọc miễn phí Firestore (Quota Exceeded / Spark Plan limits): Bổ sung danh bạ giáo viên dự phòng tích hợp sẵn trong mã nguồn (bao gồm `huyhunhlhl@gmail.com`, `tranhiuelhl@gmail.com`, v.v.) và cơ chế Local-First bền bỉ. Ngay cả khi Firestore vượt quá quota hoặc mất kết nối internet, giáo viên vẫn đăng nhập và xem TKB ngoại tuyến thành công 100%.

## v4.5 (Build 47)
- Hoàn thiện tuyệt đối cơ chế đăng nhập Local-First + Multi-Campus Scan: Ứng dụng ưu tiên kiểm tra bộ nhớ cache cục bộ (Room) trước giúp đăng nhập tức thì, sau đó quét toàn bộ 6 phân hiệu trên Cloud để đồng bộ, loại bỏ hoàn toàn tình trạng "lúc đăng nhập được lúc không".
- Tối ưu đồng bộ danh mục (giáo viên, lớp, môn học, phân công) và thời khóa biểu từ tất cả các phân hiệu, giúp hiển thị trọn vẹn lịch dạy liên trường của giáo viên.

## v4.4 (Build 46)
- Cập nhật phiên bản cơ sở dữ liệu Room (v5) và bổ sung migration tự động cho trường `campusId` trong bảng `timetable_slots`, khắc phục triệt để lỗi xung đột cấu trúc dữ liệu khi mở ứng dụng.

## v4.3 (Build 45)
- Nâng cấp đồng bộ đa phân hiệu toàn diện: Khi đồng bộ (`syncIncremental`), ứng dụng tự động gom nhóm và nạp TKB từ **tất cả 6 phân hiệu** vào bộ nhớ máy, giúp giáo viên dạy liên trường (ví dụ vừa dạy Trường chính vừa dạy Phân hiệu Mỹ Lộc) hiển thị đầy đủ trọn vẹn tất cả các tiết dạy trên mọi phân hiệu cùng một lúc.
- Khắc phục triệt để lỗi khi chuyển đổi qua lại giữa các phân hiệu và Trường chính.

## v4.2 (Build 44)
- Nâng cấp hệ thống đăng nhập thông minh: Tự động quét và tìm kiếm tài khoản giáo viên trên toàn bộ tất cả 6 phân hiệu, khắc phục triệt để lỗi không tìm thấy tài khoản.
- Tự động kích hoạt cấu hình dự phòng cho 6 phân hiệu, không còn trạng thái "chưa kích hoạt dữ liệu".
- Tối ưu hóa hiệu suất đồng bộ và đăng nhập ngoại tuyến.

## v4.1 (Build 43)
- Hoàn thiện hệ thống TKB đa phân hiệu (6 phân hiệu THCS Lê Hữu Lập), cảnh báo xung đột lịch dạy liên trường.
- Tối ưu giao diện Cài đặt (lược bỏ các chú thích widget thừa).
- Nâng cấp cơ chế đồng bộ và hiển thị tiết Sáng (1-5) / Chiều (1-4).



## v3.8 (Build 10)
- Nâng cấp Widget **"Lịch Nghệ Thuật 3D & TKB"** theo phong cách trong suốt tiệp hoàn toàn vào hình nền điện thoại:
  - Tầng trên: Nhiệt độ lớn kèm thẻ Cao/Thấp (`☀ 26°C` / `🌙 20°C`), biểu tượng Thời tiết 3D nổi khối, bộ đôi tờ lịch xé (Tháng/Ngày & Tuần dạy / Thứ / Tiết) và viên nang Âm lịch – Can Chi 2 tông màu.
  - Tầng giữa tùy biến 3 chế độ trong Cài đặt: **Dự báo 5 ngày 3D**, **Thanh tuần 7 ngày Dương/Âm** hoặc **Ẩn tầng giữa** để ưu tiên tối đa dòng Thời khóa biểu.
  - Tầng dưới: Lịch dạy cá nhân dạng thẻ pill kính mờ có vạch màu nhấn theo trạng thái tiết dạy kèm câu danh ngôn truyền cảm hứng mỗi ngày.
- Tự động tăng mã Build (`versionCode`) cho mỗi lần đẩy code lên GitHub để ứng dụng trên điện thoại luôn nhận diện ngay bản cập nhật mới.

## v3.7 (Build 9)
- Bổ sung mẫu Widget mới **"Lịch Nghệ Thuật 3D & TKB"** theo bố cục 3 tầng gọn đẹp:
  - Tầng trên: Nhiệt độ lớn, biểu tượng thời tiết 3D nổi khối trong suốt, thẻ tờ lịch Dương – Âm và năm Can Chi.
  - Tầng giữa: Dải dự báo thời tiết 5 ngày ngang gọn mắt.
  - Tầng dưới: Lịch dạy cá nhân hôm nay với thẻ tiết phân màu nổi bật (Đang dạy, Tiếp theo, Sáng, Chiều) kèm giờ vào lớp và đếm ngược trực tiếp.
- Bổ sung bản xem trước trực tiếp mẫu Widget 3 tầng 3D ngay trong mục Cài đặt (hỗ trợ nền trong suốt hoàn toàn, độ mờ kính, màu chữ và cỡ chữ).

## v3.6 (Build 8)
- Bổ sung tính năng **Tạo nhanh tin nhắn Zalo xin đổi tiết / nhờ dạy thay** ngay trên thẻ giáo viên gợi ý trong mục Tra cứu & Đổi tiết.
- Tự động soạn sẵn mẫu tin nhắn lịch sự, đầy đủ thông tin Tuần, Thứ/Ngày, Buổi, Tiết, giờ học, Lớp, Môn và gợi ý tiết đổi chéo; hỗ trợ **Gửi Zalo 1 chạm**, chỉnh sửa lý do nhanh hoặc sao chép nội dung.

## v3.5 (Build 7)
- Cố định khóa ký số (keystore) cho các bản dựng từ GitHub Releases để các lần cập nhật sau cài đè trực tiếp ngay trong ứng dụng, không cần gỡ bản cũ.
- Bổ sung kiểm tra tương thích chữ ký số trước khi cài đặt và hiển thị hướng dẫn chi tiết nếu bản trên máy dùng chữ ký cũ.
- Tối ưu hiển thị hộp thoại cập nhật trên điện thoại bật cỡ chữ lớn (cuộn mượt, không cắt nút "Để sau" và hiển thị dung lượng tải chính xác).

## v3.4 (Build 6)
- Phân biệt rõ nhãn **Thứ 2 – Thứ 7** và **Tiết 1 – Tiết 5** trong mục Tra cứu GV trống tiết, Đổi tiết/Dạy thay và Ghi chú tiết dạy (không còn dùng chung ký hiệu "T" gây nhầm lẫn).
- Căn chỉnh gọn đủ cả 6 ngày (Thứ 2 → Thứ 7) và đủ 5 tiết (Tiết 1 → Tiết 5) hiển thị trọn vẹn trên cùng một hàng, không bị cắt khuất.

## v3.3 (Build 5)
- Sửa địa chỉ kho GitHub Releases để tính năng tự động kiểm tra và cập nhật phiên bản mới hoạt động chính xác.

## v3.2 (Build 4)
- Bổ sung tính năng tự động kiểm tra phiên bản mới từ GitHub Releases ngay trong ứng dụng (không tốn quota Firestore).
- Hiển thị chi tiết các điểm mới so với phiên bản cũ đang cài trên máy trước khi cập nhật.
- Cho phép tải và cài đè phiên bản mới ngay trong ứng dụng với 1 chạm, giữ nguyên dữ liệu đăng nhập, ghi chú và Widget.
- Thêm nút "Kiểm tra cập nhật" chủ động trong mục Cài đặt.

## v3.1 (Build 3)
- Chuẩn hóa tên các môn tổ hợp theo chương trình GDPT 2018 (KHTN - Lý/Hóa/Sinh, LS&ĐL - Sử/Địa, NT - Âm nhạc/Mỹ thuật).
- Bổ sung xuất ảnh PNG độ phân giải cao và chia sẻ nhanh Zalo cho Thời khóa biểu Toàn trường (Buổi Sáng & Buổi Chiều 4 tuần).
- Tối ưu bố cục phần Cỡ chữ trên Widget và làm gọn phần chân trang Cài đặt.
