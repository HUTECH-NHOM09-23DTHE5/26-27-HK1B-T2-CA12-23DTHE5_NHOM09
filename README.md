# Smart Home Hub - Điều khiển nhà thông minh bằng lệnh văn bản/giọng nói qua mạng

Đồ án cuối kỳ môn **Lập trình mạng máy tính** - Khoa Công nghệ thông tin, HUTECH.

**Nhóm 09** | Ngôn ngữ: Java | IDE: Apache NetBeans (project Ant)

## 1. Thành viên và đóng góp

Lớp: 23DTHE5

| MSSV | Họ và tên | Công việc đã thực hiện | Merge Requests |
| --- | --- | --- | --- |
| 2380601321 | Võ Ngọc Đức Mạnh | Khởi tạo project NetBeans, package `common` | Commit `c53449a` (đẩy trực tiếp lên `main`) |
| 2380600044 | Khương Hồng Anh | Hub Server: `logic`, `network`, `ui` | #11, #14, #16 |
| 2380614696 | Đinh Nguyễn Hoàng Trang Nhã | Thiết bị giả lập: `model`, `network`, `ui` | #3, #5 |
| 2380615004 | Nguyễn Thái Phong | Client: `network`, `voice`, `ui` | #7, #9 |

## 2. Giới thiệu

Ứng dụng cho phép người dùng điều khiển các thiết bị trong nhà (đèn, quạt, điều hòa) bằng câu lệnh văn bản, ví dụ **"Bật đèn phòng khách"**. Câu lệnh được gửi qua mạng đến **Hub Server**, Hub phân tích lệnh rồi chuyển lệnh điều khiển đến đúng thiết bị và báo kết quả lại cho người dùng.

Trọng tâm của đề tài là **độ ổn định của luồng truyền tin** giữa các chương trình: gửi đúng gói tin, hiểu đúng lệnh, xử lý nhiều thiết bị/người dùng cùng lúc và cập nhật trạng thái tức thì. Chức năng nhập lệnh bằng giọng nói chỉ là phần hỗ trợ nhập liệu cho Client.

## 3. Kiến trúc hệ thống

Hệ thống gồm 3 chương trình độc lập, giao tiếp qua **TCP** bằng bản tin **JSON** (mỗi bản tin một dòng):

```
 Client (người dùng)  <--TCP/JSON-->  Hub Server  <--TCP/JSON-->  Thiết bị giả lập
```

| Thành phần | Vai trò |
| --- | --- |
| **Hub Server** | Nhận kết nối đa luồng, xác thực, phân tích lệnh, định tuyến lệnh đến thiết bị, theo dõi online/offline bằng Heartbeat, phát lại trạng thái cho mọi Client |
| **Client** | Giao diện Swing để nhập lệnh văn bản/giọng nói, hiển thị phản hồi và danh sách thiết bị theo phòng |
| **Thiết bị giả lập** | Cửa sổ mô phỏng đèn, quạt, điều hòa; nhận lệnh, đổi trạng thái, trả ACK; có nút giả lập mất mạng |

### Luồng xử lý một lệnh

1. Client đăng nhập, sau đó gửi `CMD` (có mã yêu cầu) kèm câu lệnh.
2. Hub phân tích câu lệnh thành: hành động, loại thiết bị, vị trí.
3. Hub gửi `SET` xuống đúng thiết bị.
4. Thiết bị đổi trạng thái và trả `ACK` kèm đúng mã yêu cầu.
5. Hub trả kết quả cho Client và phát `UPDATE` cho các Client khác.
6. Quá thời gian chờ mà không có ACK thì Hub trả lỗi `TIMEOUT`.

### Các loại bản tin

`REGISTER`, `LOGIN`, `CMD`, `SET`, `ACK`, `ERROR`, `UPDATE`, `STATE_SYNC`, `PING`, `PONG`

Ví dụ một bản tin lệnh:

```json
{"id":"3d35a0d7","type":"CMD","sender":"client1","target":"HUB","payload":{"text":"Bật đèn phòng khách"},"timestamp":1797760300909}
```

## 4. Cấu trúc mã nguồn

```
26-27-HK1B-T2-CA12-23DTHE5_NHOM09/
├── nbproject/           Cấu hình project NetBeans (Ant)
└── src/
    ├── common/          Dùng chung: Message, DeviceInfo, ProtocolConstants,
    │                    ErrorCode, Config, JsonHelper
    ├── server/          Hub Server
    │   ├── network/     Nhận kết nối, xử lý từng kết nối, Heartbeat
    │   ├── logic/       Phân tích lệnh, quản lý thiết bị, định tuyến
    │   └── ui/          Cửa sổ giám sát thiết bị và log
    ├── client/          Ứng dụng điều khiển
    │   ├── network/     Kết nối tới Hub
    │   ├── voice/       Nhập lệnh bằng giọng nói
    │   └── ui/          Giao diện Swing
    └── device/          Thiết bị giả lập
        ├── network/     Kết nối, đăng ký, trả ACK/PONG
        ├── model/       Trạng thái thiết bị
        └── ui/          Giao diện mô phỏng
```

## 5. Công nghệ

- Java SE (Socket TCP, đa luồng)
- Java Swing (giao diện)
- Gson 2.10.1 (xử lý JSON)
- Voice Typing của Windows (nhập lệnh bằng giọng nói)
- Apache NetBeans, build bằng Ant

## 6. Hướng dẫn chạy

### Yêu cầu

- JDK 26 (project đang đặt Source/Binary Format là 26)
- Apache NetBeans
- File `gson-2.10.1.jar` (không đưa lên Git, tự tải về)
- Windows và kết nối Internet nếu dùng nhập lệnh bằng giọng nói

### Mở project

1. Clone repository:
   ```
   git clone https://github.com/HUTECH-NHOM09-23DTHE5/26-27-HK1B-T2-CA12-23DTHE5_NHOM09.git
   ```
2. Trong NetBeans: **File → Open Project**, chọn thư mục vừa clone.
3. Chuột phải **Libraries**, xóa dòng Gson bị báo lỗi (nếu có), rồi chọn **Add JAR/Folder** và trỏ tới file `gson-2.10.1.jar` trên máy.
4. Đặt bảng mã UTF-8: **Properties → Sources → Encoding: UTF-8**.
5. Để tiếng Việt hiển thị đúng: **Properties → Run → VM Options**:
   ```
   -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8
   ```

### Chạy thử

Chuột phải vào file → **Run File** (Shift+F6), theo thứ tự:

1. `server/network/HubServer.java` (cổng mặc định **9090**, đổi trong `common/Config.java`)
2. `device/ui/DeviceFrame.java` (mở nhiều lần nếu cần nhiều thiết bị)
3. `client/ui/ClientMainFrame.java`

Tài khoản mẫu: `admin` / `admin123`, `client1` / `123456`, `client2` / `123456`. Mã bí mật của thiết bị: `smarthome2026`.

Khi chạy trên nhiều máy trong cùng mạng LAN, nhập địa chỉ IP của máy chạy Hub vào Client và Thiết bị (không dùng `localhost`), đồng thời cho phép cổng 9090 qua tường lửa Windows.

### Lệnh mẫu

- `Bật đèn phòng khách`
- `Tắt quạt phòng ngủ`
- `Đặt điều hòa phòng ngủ 25 độ`
- `Chỉnh quạt phòng khách số 2`
- `Xem trạng thái đèn phòng bếp`

Điều hòa nhận 16 đến 30 độ, quạt có tốc độ 1 đến 3. Phòng hỗ trợ: phòng khách, phòng ngủ, phòng bếp, phòng tắm.

## 7. Tiến độ

- [x] Package `common`: bản tin JSON, hằng số giao thức, mã lỗi, cấu hình
- [x] Bộ phân tích lệnh (`CommandParser`)
- [x] Hub Server: nhận kết nối, đăng ký, định tuyến lệnh
- [x] Mã yêu cầu, ACK, timeout
- [x] Heartbeat và phát hiện thiết bị offline
- [x] Thiết bị giả lập
- [x] Client giao diện Swing
- [x] Xác thực đơn giản (đăng nhập, mã bí mật thiết bị)
- [x] Nhập lệnh bằng giọng nói

## 8. Quy trình làm việc nhóm

- Mỗi việc có một Issue, giao cho đúng một người.
- Làm trên nhánh `feature/<MSSV>-issue-<số>-<tên>`, không đẩy trực tiếp lên `main`.
- Commit theo dạng `feat:`, `fix:`, `refactor:`, `docs:`.
- Gộp vào `main` qua Pull Request, cần thành viên khác duyệt.
- Mỗi class có khối comment `@author` ghi họ tên, MSSV, lớp của người viết.