package server.logic;

import common.DeviceInfo;
import common.ProtocolConstants;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import server.network.DeviceHandler;

/**
 * Danh sách thiết bị Hub đang quản lý: thông tin, trạng thái on/off, online/offline
 * và kết nối (DeviceHandler) của từng thiết bị. An toàn khi nhiều luồng cùng truy cập.
 * Thiết bị mất kết nối vẫn được giữ lại trong danh sách với trạng thái offline.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class DeviceRegistry {

    private final Map<String, DeviceInfo> devices = new ConcurrentHashMap<>();
    private final Map<String, DeviceHandler> handlers = new ConcurrentHashMap<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /** Đăng ký hàm được gọi mỗi khi danh sách hoặc trạng thái thiết bị thay đổi (có thể ở luồng bất kỳ). */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void fireChanged() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException ex) {
                // listener lỗi không được làm hỏng luồng xử lý mạng
            }
        }
    }

    /**
     * Thiết bị kết nối (hoặc kết nối lại). Trả về handler cũ nếu id này đang có một kết nối khác
     * để người gọi đóng kết nối cũ; trả về null nếu không có.
     */
    public DeviceHandler register(DeviceInfo info, DeviceHandler handler) {
        info.setOnline(true);
        devices.put(info.getId(), info);
        DeviceHandler old = handlers.put(info.getId(), handler);
        fireChanged();
        return (old != null && old != handler) ? old : null;
    }

    /**
     * Đánh dấu offline, nhưng chỉ khi handler này vẫn là kết nối hiện tại của thiết bị
     * (tránh kết nối cũ bị đóng làm thiết bị vừa kết nối lại thành offline).
     */
    public boolean markOffline(String deviceId, DeviceHandler handler) {
        if (deviceId == null || !handlers.remove(deviceId, handler)) {
            return false;
        }
        DeviceInfo info = devices.get(deviceId);
        if (info != null) {
            info.setOnline(false);
        }
        fireChanged();
        return true;
    }

    public DeviceInfo get(String id) {
        return id == null ? null : devices.get(id);
    }

    public DeviceHandler getHandler(String id) {
        return id == null ? null : handlers.get(id);
    }

    /** Tìm thiết bị theo loại và phòng (room = null thì lấy mọi phòng). */
    public List<DeviceInfo> find(String type, String room) {
        List<DeviceInfo> result = new ArrayList<>();
        for (DeviceInfo d : devices.values()) {
            if (type != null && !type.equals(d.getType())) {
                continue;
            }
            if (room != null && !room.equals(d.getRoom())) {
                continue;
            }
            result.add(d);
        }
        result.sort(Comparator.comparing(DeviceInfo::getId));
        return result;
    }

    /** Bản sao toàn bộ thiết bị (sắp xếp theo id), dùng để gửi STATE_SYNC và vẽ bảng giám sát. */
    public List<DeviceInfo> snapshot() {
        List<DeviceInfo> list = new ArrayList<>();
        for (DeviceInfo d : devices.values()) {
            list.add(d.copy());
        }
        list.sort(Comparator.comparing(DeviceInfo::getId));
        return list;
    }

    /** Các kết nối thiết bị đang online (cho HeartbeatService). */
    public List<DeviceHandler> onlineHandlers() {
        return new ArrayList<>(handlers.values());
    }

    /** Cập nhật trạng thái theo giá trị thiết bị báo về. */
    public void updateState(String deviceId, boolean on, int value) {
        DeviceInfo d = get(deviceId);
        if (d == null) {
            return;
        }
        d.setOn(on);
        d.setValue(value);
        fireChanged();
    }

    /** Suy ra trạng thái mới từ hành động đã gửi (dùng khi ACK của thiết bị không kèm trạng thái). */
    public void applyAction(String deviceId, String action, int value) {
        DeviceInfo d = get(deviceId);
        if (d == null) {
            return;
        }
        if (ProtocolConstants.ACTION_ON.equals(action)) {
            d.setOn(true);
        } else if (ProtocolConstants.ACTION_OFF.equals(action)) {
            d.setOn(false);
        } else if (ProtocolConstants.ACTION_SET_VALUE.equals(action)) {
            d.setOn(true);
            d.setValue(value);
        }
        fireChanged();
    }

    public int size() {
        return devices.size();
    }

    public int onlineCount() {
        return handlers.size();
    }
}
