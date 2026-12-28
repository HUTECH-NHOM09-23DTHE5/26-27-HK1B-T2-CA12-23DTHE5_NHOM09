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
 * Danh sach thiet bi Hub dang quan ly: thong tin, trang thai on/off, online/offline
 * va ket noi (DeviceHandler) cua tung thiet bi. An toan khi nhieu luong cung truy cap.
 * Thiet bi mat ket noi van duoc giu lai trong danh sach voi trang thai offline.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class DeviceRegistry {

    private final Map<String, DeviceInfo> devices = new ConcurrentHashMap<>();
    private final Map<String, DeviceHandler> handlers = new ConcurrentHashMap<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /** Dang ky ham duoc goi moi khi danh sach hoac trang thai thiet bi thay doi (co the o luong bat ky). */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void fireChanged() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException ex) {
                // listener loi khong duoc lam hong luong xu ly mang
            }
        }
    }

    /**
     * Thiet bi ket noi (hoac ket noi lai). Tra ve handler cu neu id nay dang co mot ket noi khac
     * de nguoi goi dong ket noi cu; tra ve null neu khong co.
     */
    public DeviceHandler register(DeviceInfo info, DeviceHandler handler) {
        info.setOnline(true);
        devices.put(info.getId(), info);
        DeviceHandler old = handlers.put(info.getId(), handler);
        fireChanged();
        return (old != null && old != handler) ? old : null;
    }

    /**
     * Danh dau offline, nhung chi khi handler nay van la ket noi hien tai cua thiet bi
     * (tranh ket noi cu bi dong lam thiet bi vua ket noi lai thanh offline).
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

    /** Tim thiet bi theo loai va phong (room = null thi lay moi phong). */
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

    /** Ban sao toan bo thiet bi (sap xep theo id), dung de gui STATE_SYNC va ve bang giam sat. */
    public List<DeviceInfo> snapshot() {
        List<DeviceInfo> list = new ArrayList<>();
        for (DeviceInfo d : devices.values()) {
            list.add(d.copy());
        }
        list.sort(Comparator.comparing(DeviceInfo::getId));
        return list;
    }

    /** Cac ket noi thiet bi dang online (cho HeartbeatService). */
    public List<DeviceHandler> onlineHandlers() {
        return new ArrayList<>(handlers.values());
    }

    /** Cap nhat trang thai theo gia tri thiet bi bao ve. */
    public void updateState(String deviceId, boolean on, int value) {
        DeviceInfo d = get(deviceId);
        if (d == null) {
            return;
        }
        d.setOn(on);
        d.setValue(value);
        fireChanged();
    }

    /** Suy ra trang thai moi tu hanh dong da gui (dung khi ACK cua thiet bi khong kem trang thai). */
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
