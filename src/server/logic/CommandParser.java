package server.logic;

import common.Config;
import common.ErrorCode;
import common.ProtocolConstants;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phân tích câu lệnh văn bản (có dấu hoặc không dấu) thành: hành động, loại thiết bị, vị trí, giá trị.
 * Ví dụ: "Đặt điều hòa phòng ngủ 25 độ" -> SET_VALUE, ac, bedroom, 25.
 * Lớp này không phụ thuộc mạng nên có thể chạy thử riêng bằng hàm main.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public final class CommandParser {

    private CommandParser() {
    }

    // ===== Mã phòng (khớp với DeviceInfo.room) =====
    public static final String ROOM_LIVING  = "living_room";
    public static final String ROOM_BEDROOM = "bedroom";
    public static final String ROOM_KITCHEN = "kitchen";
    public static final String ROOM_BATH    = "bathroom";

    /** Kết quả phân tích. ok = false thì đọc errorCode / errorText. */
    public static final class ParsedCommand {
        private final boolean ok;
        private final String errorCode;
        private final String errorText;
        private final String action;
        private final String deviceType; // null khi targetAll = true (mọi loại thiết bị)
        private final String room;       // null nếu người dùng không nói phòng
        private final boolean hasValue;
        private final int value;
        private final boolean targetAll;

        private ParsedCommand(boolean ok, String errorCode, String errorText, String action,
                String deviceType, String room, boolean hasValue, int value, boolean targetAll) {
            this.ok = ok;
            this.errorCode = errorCode;
            this.errorText = errorText;
            this.action = action;
            this.deviceType = deviceType;
            this.room = room;
            this.hasValue = hasValue;
            this.value = value;
            this.targetAll = targetAll;
        }

        static ParsedCommand success(String action, String deviceType, String room,
                boolean hasValue, int value, boolean targetAll) {
            return new ParsedCommand(true, null, null, action, deviceType, room, hasValue, value, targetAll);
        }

        static ParsedCommand fail(String errorCode, String errorText) {
            return new ParsedCommand(false, errorCode, errorText, null, null, null, false, 0, false);
        }

        public boolean isOk() { return ok; }
        public String getErrorCode() { return errorCode; }
        public String getErrorText() { return errorText; }
        public String getAction() { return action; }
        public String getDeviceType() { return deviceType; }
        public String getRoom() { return room; }
        public boolean hasValue() { return hasValue; }
        public int getValue() { return value; }
        public boolean isTargetAll() { return targetAll; }

        @Override
        public String toString() {
            if (!ok) {
                return "FAIL[" + errorCode + "] " + errorText;
            }
            return "action=" + action + ", type=" + (deviceType != null ? deviceType : "ALL")
                    + ", room=" + room + (targetAll ? ", targetAll=true" : "")
                    + (hasValue ? ", value=" + value : "");
        }
    }

    // ===== Từ khóa (đã bỏ dấu, viết thường) =====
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

    private static final String[] KW_ALL = {"tat ca", "toan bo", "het", "moi thu", "ca nha"};
    private static final String[] KW_ANY_DEVICE = {"thiet bi", "do dien"};

    private static final Pattern NUMBER = Pattern.compile("(?<![a-z0-9])(\\d{1,3})(?![a-z0-9])");
    private static final Pattern CLAUSE_SPLIT = Pattern.compile("\\s*(?:,|;|\\||\\s+(?:va|roi|dong thoi)\\s+)\\s*");

    /** Dữ liệu thô của 1 mệnh đề trước khi kế thừa action/room từ mệnh đề bên cạnh. */
    private static final class RawClause {
        String action;
        String type;
        String room;
        boolean hasValue;
        int value;
        boolean targetAll;
        boolean mentionsAnyDevice;
    }

    /** Bỏ dấu, viết thường, chỉ giữ chữ/số/khoảng trắng. */
    static String normalize(String s) {
        String t = s.toLowerCase(Locale.ROOT).replace('\u0111', 'd');
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        return t;
    }

    /** Bỏ dấu, viết thường nhưng giữ lại dấu ',' và ';' để tách nhiều mệnh đề. */
    private static String normalizeKeepSeparators(String s) {
        String t = s.toLowerCase(Locale.ROOT).replace('\u0111', 'd');
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.replaceAll("[^a-z0-9 ,;]", " ").replaceAll("\\s+", " ").trim();
        return t;
    }

    /** Vị trí sớm nhất của một trong các từ khóa (khớp nguyên từ), -1 nếu không có. */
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

    /** Chọn nhóm có từ khóa xuất hiện sớm nhất; trả về chỉ số nhóm hoặc -1. */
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
        List<ParsedCommand> list = parseAll(text);
        if (list.isEmpty()) {
            return ParsedCommand.fail(ErrorCode.PARSE_FAILED, "Câu lệnh rỗng");
        }
        return list.get(0);
    }

    /**
     * Phân tích một câu lệnh có thể chứa 1 hoặc nhiều lệnh con (nối bằng "và", ",", ";", "rồi")
     * hoặc cụm từ "tất cả / hết / toàn bộ".
     * Ví dụ:
     * - "Bật đèn phòng khách" -> [ON, light, living_room]
     * - "Bật đèn, quạt và điều hòa phòng khách" -> 3 lệnh ON cùng phòng living_room
     * - "Tắt hết thiết bị phòng ngủ" -> [OFF, ALL, bedroom, targetAll=true]
     */
    public static List<ParsedCommand> parseAll(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Collections.singletonList(ParsedCommand.fail(ErrorCode.PARSE_FAILED, "Câu lệnh rỗng"));
        }
        String prepared = normalizeKeepSeparators(text);
        String[] parts = CLAUSE_SPLIT.split(prepared);
        List<RawClause> clauses = new ArrayList<>();
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                clauses.add(parseClause(trimmed));
            }
        }
        if (clauses.isEmpty()) {
            return Collections.singletonList(ParsedCommand.fail(ErrorCode.PARSE_FAILED, "Câu lệnh rỗng"));
        }

        // Kế thừa hành động từ trái sang phải: "Bật đèn, quạt và điều hòa phòng khách"
        String lastAction = null;
        for (RawClause c : clauses) {
            if (c.action != null) {
                lastAction = c.action;
            } else if (lastAction != null) {
                c.action = lastAction;
            }
        }

        // Kế thừa phòng từ phải sang trái: "Bật đèn và bật quạt phòng khách"
        String nextRoom = null;
        for (int i = clauses.size() - 1; i >= 0; i--) {
            RawClause c = clauses.get(i);
            if (c.room != null) {
                nextRoom = c.room;
            } else if (nextRoom != null && !c.targetAll) {
                c.room = nextRoom;
            }
        }

        // Kế thừa phòng từ trái sang phải: "Bật đèn phòng khách, điều hòa 25 độ"
        String lastRoom = null;
        for (RawClause c : clauses) {
            if (c.room != null) {
                lastRoom = c.room;
            } else if (lastRoom != null && !c.targetAll) {
                c.room = lastRoom;
            }
        }

        List<ParsedCommand> result = new ArrayList<>();
        for (RawClause c : clauses) {
            result.add(finalizeClause(c));
        }
        return result;
    }

    private static RawClause parseClause(String clauseText) {
        RawClause c = new RawClause();
        String padded = " " + normalize(clauseText) + " ";

        // 1) Hành động
        int a = pickEarliest(padded, KW_QUERY, KW_SET, KW_ON, KW_OFF);
        if (a == 0) {
            c.action = ProtocolConstants.ACTION_QUERY;
        } else if (a == 1) {
            c.action = ProtocolConstants.ACTION_SET_VALUE;
        } else if (a == 2) {
            c.action = ProtocolConstants.ACTION_ON;
        } else if (a == 3) {
            c.action = ProtocolConstants.ACTION_OFF;
        }

        // 2) Loại thiết bị
        int d = pickEarliest(padded, KW_LIGHT, KW_FAN, KW_AC);
        if (d == 0) {
            c.type = ProtocolConstants.DEVICE_LIGHT;
        } else if (d == 1) {
            c.type = ProtocolConstants.DEVICE_FAN;
        } else if (d == 2) {
            c.type = ProtocolConstants.DEVICE_AC;
        }

        // 3) Từ khóa "tất cả / hết / toàn bộ"
        c.targetAll = firstIndex(padded, KW_ALL) >= 0;
        c.mentionsAnyDevice = firstIndex(padded, KW_ANY_DEVICE) >= 0;

        // 4) Phòng (có thể không nói)
        int r = pickEarliest(padded, KW_LIVING, KW_BEDROOM, KW_KITCHEN, KW_BATH);
        if (r == 0) {
            c.room = ROOM_LIVING;
        } else if (r == 1) {
            c.room = ROOM_BEDROOM;
        } else if (r == 2) {
            c.room = ROOM_KITCHEN;
        } else if (r == 3) {
            c.room = ROOM_BATH;
        }

        // 5) Giá trị (số đầu tiên trong mệnh đề)
        Matcher m = NUMBER.matcher(padded);
        if (m.find()) {
            c.hasValue = true;
            c.value = Integer.parseInt(m.group(1));
        }
        return c;
    }

    private static ParsedCommand finalizeClause(RawClause c) {
        if (c.action == null) {
            return ParsedCommand.fail(ErrorCode.PARSE_FAILED,
                    "Không hiểu cần làm gì (hãy dùng: bật, tắt, đặt, xem)");
        }
        if (c.type == null && !(c.targetAll || c.mentionsAnyDevice)) {
            return ParsedCommand.fail(ErrorCode.PARSE_FAILED,
                    "Không biết thiết bị nào (đèn, quạt hay điều hòa)");
        }
        boolean targetAll = c.targetAll || (c.type == null && c.mentionsAnyDevice);
        String action = c.action;

        // "Bật điều hòa 25 độ" / "Bật quạt số 2" -> hiểu là đặt giá trị
        if (ProtocolConstants.ACTION_ON.equals(action) && c.hasValue
                && c.type != null && !ProtocolConstants.DEVICE_LIGHT.equals(c.type)) {
            action = ProtocolConstants.ACTION_SET_VALUE;
        }

        // Kiểm tra giá trị
        if (ProtocolConstants.ACTION_SET_VALUE.equals(action)) {
            if (c.type == null) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE,
                        "Hãy nói rõ loại thiết bị (quạt hoặc điều hòa) khi đặt giá trị");
            }
            if (ProtocolConstants.DEVICE_LIGHT.equals(c.type)) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE, "Đèn không có giá trị để đặt");
            }
            if (!c.hasValue) {
                return ParsedCommand.fail(ErrorCode.PARSE_FAILED, "Thiếu giá trị cần đặt (ví dụ: 25 độ)");
            }
            if (ProtocolConstants.DEVICE_AC.equals(c.type)
                    && (c.value < Config.AC_MIN_TEMP || c.value > Config.AC_MAX_TEMP)) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE, "Nhiệt độ điều hòa phải từ "
                        + Config.AC_MIN_TEMP + " đến " + Config.AC_MAX_TEMP + " độ");
            }
            if (ProtocolConstants.DEVICE_FAN.equals(c.type)
                    && (c.value < Config.FAN_MIN_SPEED || c.value > Config.FAN_MAX_SPEED)) {
                return ParsedCommand.fail(ErrorCode.INVALID_VALUE, "Tốc độ quạt phải từ "
                        + Config.FAN_MIN_SPEED + " đến " + Config.FAN_MAX_SPEED);
            }
        }
        return ParsedCommand.success(action, c.type, c.room, c.hasValue, c.value, targetAll);
    }

    /** Chạy thử nhanh không cần mạng: Run File (Shift+F6). */
    public static void main(String[] args) {
        String[] samples = {
            "Bật đèn phòng khách",
            "Tắt quạt phòng ngủ",
            "Đặt điều hòa phòng ngủ 25 độ",
            "Bật đèn và bật quạt và bật điều hòa phòng khách",
            "Bật đèn, quạt và điều hòa phòng khách",
            "Tắt hết thiết bị phòng ngủ",
            "Bật tất cả đèn",
            "Bật đèn phòng khách và tắt quạt phòng ngủ",
            "Bật đèn phòng khách, điều hòa 25 độ",
            "Đặt điều hòa 40 độ",
            "Làm gì đó đi",
            ""
        };
        for (String s : samples) {
            System.out.println("\"" + s + "\" -> " + parseAll(s));
        }
    }
}
