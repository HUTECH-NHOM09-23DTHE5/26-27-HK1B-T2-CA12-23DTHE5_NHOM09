package common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * Chuyển đổi Message / DeviceInfo <-> JSON. Gson an toàn khi dùng chung giữa nhiều luồng.
 * toJson trả về đúng 1 dòng (không xuống dòng), nên dùng với readLine().
 *
 * @author Họ tên: Võ Ngọc Đức Mạnh
 *         MSSV: 2380601321
 *         Lớp: 23DTHE5
 */
public final class JsonHelper {

    // Không gọi setPrettyPrinting() để bản tin luôn nằm trên 1 dòng.
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final Type DEVICE_LIST_TYPE = new TypeToken<List<DeviceInfo>>() { }.getType();

    private JsonHelper() {
    }

    /** Message -> chuỗi JSON 1 dòng. */
    public static String toJson(Message m) {
        return GSON.toJson(m);
    }

    /**
     * Chuỗi JSON -> Message. Trả về null nếu dòng rỗng, sai JSON hoặc thiếu "type".
     * Người gọi nên kiểm tra null và trả về ERROR(BAD_JSON) hoặc ghi log.
     */
    public static Message fromJson(String line) {
        if (line == null || line.trim().isEmpty()) {
            return null;
        }
        try {
            Message m = GSON.fromJson(line, Message.class);
            if (m == null || m.getType() == null || m.getType().isEmpty()) {
                return null;
            }
            return m;
        } catch (JsonParseException ex) {
            return null;
        }
    }

    // ===== Hỗ trợ payload =====

    public static JsonElement toTree(Object value) {
        return GSON.toJsonTree(value);
    }

    public static <T> T fromTree(JsonElement element, Class<T> clazz) {
        try {
            return GSON.fromJson(element, clazz);
        } catch (JsonParseException ex) {
            return null;
        }
    }

    /** Đọc danh sách thiết bị từ payload của STATE_SYNC. Không bao giờ trả null. */
    public static List<DeviceInfo> getDeviceList(Message m) {
        if (m == null || !m.has(ProtocolConstants.KEY_DEVICES)) {
            return new ArrayList<>();
        }
        try {
            List<DeviceInfo> list = GSON.fromJson(
                    m.getPayload().get(ProtocolConstants.KEY_DEVICES), DEVICE_LIST_TYPE);
            return list != null ? list : new ArrayList<DeviceInfo>();
        } catch (JsonParseException ex) {
            return new ArrayList<>();
        }
    }
}