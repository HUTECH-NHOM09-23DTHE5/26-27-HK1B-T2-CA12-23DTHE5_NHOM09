package device.model;

import common.Config;
import common.DeviceInfo;
import common.ErrorCode;
import common.ProtocolConstants;

/**
 * Mo phong trang thai va logic xu ly lenh cua mot thiet bi trong nha thong minh.
 *
 * @author Ho ten: Dinh Nguyen Hoang Trang Nha
 *         MSSV: [dien MSSV]
 *         Lop: 23DTHE5
 */
public class SimulatedDevice {

    /** Ket qua sau khi ap dung mot lenh SET len thiet bi. */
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

        // Dat gia tri mac dinh hop le theo tung loai thiet bi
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

    /** Tra ve ban sao an toan de gui qua mang hoac hien thi len giao dien. */
    public synchronized DeviceInfo snapshot() {
        return info.copy();
    }

    /**
     * Ap dung lenh SET (ON / OFF / SET_VALUE) tu Hub.
     */
    public synchronized ApplyResult applyCommand(String action, int value, boolean hasValue) {
        if (action == null) {
            return ApplyResult.fail(ErrorCode.UNKNOWN_TYPE, "Thieu hanh dong trong lenh SET", info.copy());
        }

        switch (action) {
            case ProtocolConstants.ACTION_ON:
                info.setOn(true);
                ensureValidDefaultValue();
                return ApplyResult.ok("Da bat " + info.getName(), info.copy());

            case ProtocolConstants.ACTION_OFF:
                info.setOn(false);
                return ApplyResult.ok("Da tat " + info.getName(), info.copy());

            case ProtocolConstants.ACTION_SET_VALUE:
                return applySetValue(value, hasValue);

            default:
                return ApplyResult.fail(ErrorCode.UNKNOWN_TYPE,
                        "Hanh dong khong duoc ho tro: " + action, info.copy());
        }
    }

    private ApplyResult applySetValue(int value, boolean hasValue) {
        String type = info.getType();
        if (ProtocolConstants.DEVICE_LIGHT.equals(type)) {
            return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                    "Den khong ho tro dat gia tri", info.copy());
        }
        if (!hasValue) {
            return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                    "Thieu gia tri can thiet lap", info.copy());
        }
        if (ProtocolConstants.DEVICE_AC.equals(type)) {
            if (value < Config.AC_MIN_TEMP || value > Config.AC_MAX_TEMP) {
                return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                        "Nhiet do dieu hoa phai tu " + Config.AC_MIN_TEMP + " den " + Config.AC_MAX_TEMP + " do C",
                        info.copy());
            }
            info.setOn(true);
            info.setValue(value);
            return ApplyResult.ok("Da dat " + info.getName() + " o " + value + " do C", info.copy());
        }
        if (ProtocolConstants.DEVICE_FAN.equals(type)) {
            if (value < Config.FAN_MIN_SPEED || value > Config.FAN_MAX_SPEED) {
                return ApplyResult.fail(ErrorCode.INVALID_VALUE,
                        "Toc do quat phai tu " + Config.FAN_MIN_SPEED + " den " + Config.FAN_MAX_SPEED,
                        info.copy());
            }
            info.setOn(true);
            info.setValue(value);
            return ApplyResult.ok("Da dat " + info.getName() + " o toc do " + value, info.copy());
        }
        return ApplyResult.fail(ErrorCode.INTERNAL_ERROR, "Loai thiet bi khong xac dinh", info.copy());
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