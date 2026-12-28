package server.logic;

import common.Config;
import common.ErrorCode;
import common.ProtocolConstants;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phan tich cau lenh van ban (co dau hoac khong dau) thanh: hanh dong, loai thiet bi, vi tri, gia tri.
 * Vi du: "Dat dieu hoa phong ngu 25 do" -> SET_VALUE, ac, bedroom, 25.
 * Lop nay khong phu thuoc mang nen co the chay thu rieng bang ham main.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public final class CommandParser {

    private CommandParser() {
    }

    // ===== Ma phong (khop voi DeviceInfo.room) =====
    public static final String ROOM_LIVING  = "living_room";
    public static final String ROOM_BEDROOM = "bedroom";
    public static final String ROOM_KITCHEN = "kitchen";
    public static final String ROOM_BATH    = "bathroom";

    /** Ket qua phan tich. ok = false thi doc errorCode / errorText. */
    public static final class ParsedCommand {
        private final boolean ok;
        private final String errorCode;
        private final String errorText;
        private final String action;
        private final String deviceType;
        private final String room;      // null neu nguoi dung khong noi phong
        private final boolean hasValue;
        private final int value;

        private ParsedCommand(boolean ok, String errorCode, String errorText, String action,
                String deviceType, String room, boolean hasValue, int value) {
            this.ok = ok;
            this.errorCode = errorCode;
            this.errorText = errorText;
            this.action = action;
            this.deviceType = deviceType;
            this.room = room;
            this.hasValue = hasValue;
            this.value = value;
        }

        static ParsedCommand success(String action, String deviceType, String room,
                boolean hasValue, int value) {
            return new ParsedCommand(true, null, null, action, deviceType, room, hasValue, value);
        }

        static ParsedCommand fail(String errorCode, String errorText) {
            return new ParsedCommand(false, errorCode, errorText, null, null, null, false, 0);
        }

        public boolean isOk() { return ok; }
        public String getErrorCode() { return errorCode; }
        public String getErrorText() { return errorText; }
        public String getAction() { return action; }
        public String getDeviceType() { return deviceType; }
        public String getRoom() { return room; }
        public boolean hasValue() { return hasValue; }
        public int getValue() { return value; }

        @Override
        public String toString() {
            if (!ok) {
                return "FAIL[" + errorCode + "] " + errorText;
            }
            return "action=" + action + ", type=" + deviceType + ", room=" + room
                    + (hasValue ? ", value=" + value : "");
        }
    }

    // ===== Tu khoa (da bo dau, viet thuong) =====
    private static final String[] KW_QUERY = {"xem", "kiem tra", "trang thai", "tinh trang", "hoi"};
    private static final String[] KW_SET   = {"dat", "chinh", "dieu chinh", "set"};
    private static final String[] KW_ON    = {"bat", "mo"};
    private static final String[] KW_OFF   = {"tat", "dong"};

    private static final String[] KW_LIGHT = {"den", "bong den"};
    private static final String[] KW_FAN   = {"quat"};
    private static final String[] KW_AC    = {"dieu hoa", "may lanh", "may dieu hoa", "ac"};

    private static final String[] KW_LIVING  = {"phong khach"};
    private static final String[] KW_BEDROOM = {"phong ngu"};
    private static final String[] KW_KITCHEN = {"phong bep", "nha bep", "bep"};
    private static final String[] KW_BATH    = {"phong tam", "nha tam", "nha ve sinh", "toilet", "wc"};

    private static final Pattern NUMBER = Pattern.compile("(?<![a-z0-9])(\\d{1,3})(?![a-z0-9])");

    /** Bo dau, viet thuong, chi giu chu/so/khoang trang. */
    static String normalize(String s) {
        String t = s.toLowerCase(Locale.ROOT).replace('\u0111', 'd');
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        return t;
    }

    /** Vi tri som nhat cua mot trong cac tu khoa (khop nguyen tu), -1 neu khong co. */
    private static int firstIndex(String padded, String[] keywords) {
        int best = -1;
        for (String k : keywords) {
            int i = padded.indexOf(" " + k + " ");
            if (i >= 0 && (best < 0 || i < best)) {
                best = i;
            }
        }
        return best;
    }

    /** Chon nhom co tu khoa xuat hien som nhat; tra ve chi so nhom hoac -1. */
    private static int pickEarliest(String padded, String[]... groups) {
        int bestGroup = -1;
        int bestPos = Integer.MAX_VALUE;
        for (int g = 0; g < groups.length; g++) {
            int p = firstIndex(padded, groups[g]);
            if (p >= 0 && p < bestPos) {
                bestPos = p;
                bestGroup = g;
            }
        }
        return bestGroup;
    }

    public static ParsedCommand parse(String text) {
        if (text == null || text.trim().isEmpty()) {
            return ParsedCommand.fail(ErrorCode.PARSE_FAILED, "Cau lenh rong");
        }
        String padded = " " + normalize(text) + " ";

        // 1) Hanh dong
        int a = pickEarliest(padded, KW_QUERY, KW_SET, KW_ON, KW_OFF);
        if (a < 0) {
            return ParsedCommand.fail(ErrorCode.PARSE_FAILED,
                    "Khong hieu can lam gi (hay dung: bat, tat, dat, xem)");
        }
        String action;
        switch (a) {
            case 0:  action = ProtocolConstants.ACTION_QUERY; break;
            case 1:  action = ProtocolConstants.ACTION_SET_VALUE; break;
            case 2:  action = ProtocolConstants.ACTION_ON; break;
            default: action = ProtocolConstants.ACTION_OFF; break;
        }

        // 2) Loai thiet bi
        int d = pickEarliest(padded, KW_LIGHT, KW_FAN, KW_AC);
        if (d < 0) {
            return ParsedCommand.fail(ErrorCode.PARSE_FAILED,
                    "Khong biet thiet bi nao (den, quat hay dieu hoa)");
        }
        String type;
        switch (d) {
            case 0:  type = ProtocolConstants.DEVICE_LIGHT; break;
            case 1:  type = ProtocolConstants.DEVICE_FAN; break;
            default: type = ProtocolConstants.DEVICE_AC; break;
        }

        // 3) Phong (co the khong noi)
        String room = null;
        int r = pickEarliest(padded, KW_LIVING, KW_BEDROOM, KW_KITCHEN, KW_BATH);
        if (r == 0) {
            room = ROOM_LIVING;
        } else if (r == 1) {
            room = ROOM_BEDROOM;
        } else if (r == 2) {
            room = ROOM_KITCHEN;
        } else if (r == 3) {
            room = ROOM_BATH;
        }

        // 4) Gia tri (so dau tien trong cau)
        boolean hasValue = false;
        int value = 0;
        Matcher m = NUMBER.matcher(padded);
        if (m.find()) {
            hasValue = true;
            value = Integer.parseInt(m.group(1));
        }

        // "Bat dieu hoa 25 do" / "Bat quat so 2" -> hieu la dat gia tri
        if (ProtocolConstants.ACTION_ON.equals(action) && hasValue
                && !ProtocolConstants.DEVICE_LIGHT.equals(type)) {
            action = ProtocolConstants.ACTION_SET_VALUE;
        }

        // 5) Kiem tra gia tri
        if (ProtocolConstants.ACTION_SET_VALUE.equals(action)) {
            if (ProtocolConstants.DEVICE_LIGHT.equals(type)) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE, "Den khong co gia tri de dat");
            }
            if (!hasValue) {
                return ParsedCommand.fail(ErrorCode.PARSE_FAILED, "Thieu gia tri can dat (vi du: 25 do)");
            }
            if (ProtocolConstants.DEVICE_AC.equals(type)
                    && (value < Config.AC_MIN_TEMP || value > Config.AC_MAX_TEMP)) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE, "Nhiet do dieu hoa phai tu "
                        + Config.AC_MIN_TEMP + " den " + Config.AC_MAX_TEMP + " do");
            }
            if (ProtocolConstants.DEVICE_FAN.equals(type)
                    && (value < Config.FAN_MIN_SPEED || value > Config.FAN_MAX_SPEED)) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE, "Toc do quat phai tu "
                        + Config.FAN_MIN_SPEED + " den " + Config.FAN_MAX_SPEED);
            }
        }
        return ParsedCommand.success(action, type, room, hasValue, value);
    }

    /** Chay thu nhanh khong can mang: Run File (Shift+F6). */
    public static void main(String[] args) {
        String[] samples = {
            "Bật đèn phòng khách",
            "Tắt quạt phòng ngủ",
            "Đặt điều hòa phòng ngủ 25 độ",
            "bat dieu hoa 18 do",
            "Chỉnh quạt phòng khách số 2",
            "Xem trạng thái đèn phòng bếp",
            "Đặt điều hòa 40 độ",
            "Đặt đèn phòng khách 5",
            "Làm gì đó đi",
            ""
        };
        for (String s : samples) {
            System.out.println("\"" + s + "\" -> " + parse(s));
        }
    }
}
