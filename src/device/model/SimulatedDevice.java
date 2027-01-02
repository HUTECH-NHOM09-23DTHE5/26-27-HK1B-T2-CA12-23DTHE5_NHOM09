package device.model;

import common.Config;
import common.DeviceInfo;
import common.ErrorCode;
import common.ProtocolConstants;

/**
 * Mô phỏng trạng thái và logic xử lý lệnh của một thiết bị trong nhà thông minh.
 *
 * @author Họ tên: Đinh Nguyễn Hoàng Trang Nhã
 *         MSSV: 2380614696
 *         Lớp: 23DTHE5
 */
public class SimulatedDevice {

    /** Kết quả sau khi áp dụng một lệnh SET lên thiết bị. */
    public static final class ApplyResult {
        private final boolean ok;
        private final String errorCode;
        private final String message;
        private final DeviceInfo snapshot;

        private ApplyResult(boolean ok, String errorCode, String message, DeviceInfo snapshot) {
            this.ok = ok;
            this.errorCode = errorCode;
            this.message = message;
            this.snapshot = snapshot;
        }

        public static ApplyResult ok(String message, DeviceInfo snapshot) {
            return new ApplyResult(true, null, message, snapshot);
        }

        public static ApplyResult fail(String errorCode, String message, DeviceInfo snapshot) {
            return new ApplyResult(false, errorCode, message, snapshot);
        }

        public boolean isOk() { return ok; }
        public String getErrorCode() { return errorCode; }
        public String getMessage() { return message; }
        public DeviceInfo getSnapshot() { return snapshot; }
    }

    private final DeviceInfo info;

    public SimulatedDevice(String type, String room, String name) {
        String id = DeviceInfo.makeId(type, room);
        this.info = new DeviceInfo(id, name, room, type);
        this.info.setOn(false);
        this.info.setOnline(false);

        // Đặt giá trị mặc định hợp lệ theo từng loại thiết bị
        if (ProtocolConstants.DEVICE_AC.equals(type)) {
            this.info.setValue(25);
        } else if (ProtocolConstants.DEVICE_FAN.equals(type)) {
            this.info.setValue(1);
        } else {
            this.info.setValue(0);
        }
    }

    public synchronized String getId() {
        return info.getId();
    }

    public synchronized void setOnline(boolean online) {
        info.setOnline(online);
    }

    /** Trả về bản sao an toàn để gửi qua mạng hoặc hiển thị lên giao diện. */
    public synchronized DeviceInfo snapshot() {
        return info.copy();
    }

    /**
     * Áp dụng lệnh SET (ON / OFF / SET_VALUE) từ Hub.
     */
    public synchronized ApplyResult applyCommand(String action, int value, boolean hasValue) {
        if (action == null) {
            return ApplyResult.fail(ErrorCode.UNKNOWN_TYPE, "Thiếu hành động trong lệnh SET", info.copy());
        }

        switch (action) {
            case ProtocolConstants.ACTION_ON:
                info.setOn(true);
                ensureValidDefaultValue();
                return ApplyResult.ok("Đã bật " + info.getName(), info.copy());

            case ProtocolConstants.ACTION_OFF:
                info.setOn(false);
                return ApplyResult.ok("Đã tắt " + info.getName(), info.copy());

            case ProtocolConstants.ACTION_SET_VALUE:
                return applySetValue(value, hasValue);

            default:
                return ApplyResult.fail(ErrorCode.UNKNOWN_TYPE,
                        "Hành động không được hỗ trợ: " + action, info.copy());
        }
    }

    private ApplyResult applySetValue(int value, boolean hasValue) {
        String type = info.getType();
        if (ProtocolConstants.DEVICE_LIGHT.equals(type)) {
            return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                    "Đèn không hỗ trợ đặt giá trị", info.copy());
        }
        if (!hasValue) {
            return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                    "Thiếu giá trị cần thiết lập", info.copy());
        }
        if (ProtocolConstants.DEVICE_AC.equals(type)) {
            if (value < Config.AC_MIN_TEMP || value > Config.AC_MAX_TEMP) {
                return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                        "Nhiệt độ điều hòa phải từ " + Config.AC_MIN_TEMP + " đến " + Config.AC_MAX_TEMP + " độ C",
                        info.copy());
            }
            info.setOn(true);
            info.setValue(value);
            return ApplyResult.ok("Đã đặt " + info.getName() + " ở " + value + " độ C", info.copy());
        }
        if (ProtocolConstants.DEVICE_FAN.equals(type)) {
            if (value < Config.FAN_MIN_SPEED || value > Config.FAN_MAX_SPEED) {
                return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                        "Tốc độ quạt phải từ " + Config.FAN_MIN_SPEED + " đến " + Config.FAN_MAX_SPEED,
                        info.copy());
            }
            info.setOn(true);
            info.setValue(value);
            return ApplyResult.ok("Đã đặt " + info.getName() + " ở tốc độ " + value, info.copy());
        }
        return ApplyResult.fail(ErrorCode.INTERNAL_ERROR, "Loại thiết bị không xác định", info.copy());
    }

    private void ensureValidDefaultValue() {
        String type = info.getType();
        if (ProtocolConstants.DEVICE_AC.equals(type)
                && (info.getValue() < Config.AC_MIN_TEMP || info.getValue() > Config.AC_MAX_TEMP)) {
            info.setValue(25);
        } else if (ProtocolConstants.DEVICE_FAN.equals(type)
                && (info.getValue() < Config.FAN_MIN_SPEED || info.getValue() > Config.FAN_MAX_SPEED)) {
            info.setValue(1);
        }
    }
}