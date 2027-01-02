package common;

/**
 * Các hằng số của giao thức: loại bản tin, vai trò, hành động, khóa payload.
 *
 * @author Họ tên: Võ Ngọc Đức Mạnh
 *         MSSV: 2380601321
 *         Lớp: 23DTHE5
 */
public final class ProtocolConstants {

    private ProtocolConstants() {
    }

    // ===== Loại bản tin (Message.type) =====
    public static final String TYPE_REGISTER   = "REGISTER";   // thiết bị / client đăng ký với Hub
    public static final String TYPE_LOGIN      = "LOGIN";      // client đăng nhập
    public static final String TYPE_CMD        = "CMD";        // Client -> Hub: lệnh điều khiển (văn bản)
    public static final String TYPE_SET        = "SET";        // Hub -> Device: lệnh đã phân tích
    public static final String TYPE_ACK        = "ACK";        // xác nhận thành công (cùng id với yêu cầu)
    public static final String TYPE_ERROR      = "ERROR";      // phản hồi lỗi (cùng id với yêu cầu nếu có)
    public static final String TYPE_UPDATE     = "UPDATE";     // Hub -> Client: trạng thái 1 thiết bị thay đổi
    public static final String TYPE_STATE_SYNC = "STATE_SYNC"; // Hub -> Client: toàn bộ thiết bị (khi mới kết nối)
    public static final String TYPE_PING       = "PING";
    public static final String TYPE_PONG       = "PONG";

    // ===== Vai trò khi kết nối =====
    public static final String ROLE_HUB    = "HUB";
    public static final String ROLE_CLIENT = "CLIENT";
    public static final String ROLE_DEVICE = "DEVICE";

    // ===== Trạng thái phản hồi (Message.status) =====
    public static final String STATUS_OK    = "OK";
    public static final String STATUS_ERROR = "ERROR";

    // ===== Hành động (Message.action) =====
    public static final String ACTION_ON        = "ON";
    public static final String ACTION_OFF       = "OFF";
    public static final String ACTION_SET_VALUE = "SET_VALUE"; // đặt nhiệt độ / tốc độ quạt
    public static final String ACTION_QUERY     = "QUERY";     // xem trạng thái

    // ===== Loại thiết bị (DeviceInfo.type) =====
    public static final String DEVICE_LIGHT = "light";
    public static final String DEVICE_FAN   = "fan";
    public static final String DEVICE_AC    = "ac";

    // ===== Khóa trong payload =====
    public static final String KEY_TEXT      = "text";       // câu lệnh gốc của người dùng
    public static final String KEY_MESSAGE   = "message";    // thông báo hiển thị cho người dùng
    public static final String KEY_ROLE      = "role";
    public static final String KEY_USER      = "user";
    public static final String KEY_PASSWORD  = "password";
    public static final String KEY_SECRET    = "secret";     // mã bí mật khi thiết bị REGISTER
    public static final String KEY_DEVICE    = "device";     // 1 DeviceInfo
    public static final String KEY_DEVICES   = "devices";    // danh sách DeviceInfo
    public static final String KEY_DEVICE_ID = "deviceId";
    public static final String KEY_VALUE     = "value";
}