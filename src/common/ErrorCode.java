package common;

/**
 * Mã lỗi dùng chung cho cả Hub, Client và Device.
 *
 * @author Họ tên: Võ Ngọc Đức Mạnh
 *         MSSV: 2380601321
 *         Lớp: 23DTHE5
 */
public final class ErrorCode {

    private ErrorCode() {
    }

    public static final String BAD_JSON          = "BAD_JSON";          // bản tin không phải JSON hợp lệ
    public static final String UNKNOWN_TYPE      = "UNKNOWN_TYPE";      // loại bản tin không hỗ trợ
    public static final String NOT_AUTHENTICATED = "NOT_AUTHENTICATED"; // chưa đăng nhập / chưa đăng ký
    public static final String AUTH_FAILED       = "AUTH_FAILED";       // sai tài khoản / mã bí mật
    public static final String PARSE_FAILED      = "PARSE_FAILED";      // không hiểu câu lệnh
    public static final String DEVICE_NOT_FOUND  = "DEVICE_NOT_FOUND";  // không có thiết bị phù hợp
    public static final String DEVICE_OFFLINE    = "DEVICE_OFFLINE";    // thiết bị đang offline
    public static final String INVALID_VALUE     = "INVALID_VALUE";     // giá trị ngoài phạm vi
    public static final String TIMEOUT           = "TIMEOUT";           // quá hạn chờ ACK
    public static final String INTERNAL_ERROR    = "INTERNAL_ERROR";    // lỗi không xác định ở Hub

    /** Mô tả ngắn gọn để hiển thị cho người dùng. */
    public static String describe(String code) {
        if (code == null) {
            return "Lỗi không xác định";
        }
        switch (code) {
            case BAD_JSON:          return "Bản tin không đúng định dạng JSON";
            case UNKNOWN_TYPE:      return "Loại bản tin không được hỗ trợ";
            case NOT_AUTHENTICATED: return "Chưa đăng nhập hoặc chưa đăng ký";
            case AUTH_FAILED:       return "Sai tên đăng nhập hoặc mã bí mật";
            case PARSE_FAILED:      return "Không hiểu câu lệnh";
            case DEVICE_NOT_FOUND:  return "Không tìm thấy thiết bị";
            case DEVICE_OFFLINE:    return "Thiết bị đang offline";
            case INVALID_VALUE:     return "Giá trị không hợp lệ";
            case TIMEOUT:           return "Thiết bị không phản hồi (quá thời gian chờ)";
            default:                return "Lỗi hệ thống";
        }
    }
}