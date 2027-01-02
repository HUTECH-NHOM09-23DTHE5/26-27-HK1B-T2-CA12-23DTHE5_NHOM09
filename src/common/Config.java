package common;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Cấu hình chung. Mọi số liên quan tới mạng đều đặt ở đây để không viết cứng rải rác.
 *
 * @author Họ tên: Võ Ngọc Đức Mạnh
 *         MSSV: 2380601321
 *         Lớp: 23DTHE5
 */
public final class Config {

    private Config() {
    }

    /** Địa chỉ Hub mặc định; Client/Device cho phép nhập IP khác khi chạy trên nhiều máy. */
    public static final String DEFAULT_HUB_HOST = "localhost";
    public static final int HUB_PORT = 9090;

    /** Bảng mã dùng cho mọi BufferedReader / PrintWriter (tránh lỗi tiếng Việt). */
    public static final Charset CHARSET = StandardCharsets.UTF_8;

    /** Thời gian tối đa chờ thiết bị trả ACK sau khi Hub gửi SET. */
    public static final int ACK_TIMEOUT_MS = 5000;

    /** Chu kỳ Hub gửi PING. */
    public static final int HEARTBEAT_INTERVAL_MS = 5000;

    /** Quá thời gian này mà không nhận được gì từ thiết bị thì coi là offline. */
    public static final int HEARTBEAT_TIMEOUT_MS = 15000;

    /** Thời gian chờ kết nối Socket tới Hub. */
    public static final int CONNECT_TIMEOUT_MS = 3000;

    /** Khoảng giá trị hợp lệ. */
    public static final int AC_MIN_TEMP = 16;
    public static final int AC_MAX_TEMP = 30;
    public static final int FAN_MIN_SPEED = 1;
    public static final int FAN_MAX_SPEED = 3;
}