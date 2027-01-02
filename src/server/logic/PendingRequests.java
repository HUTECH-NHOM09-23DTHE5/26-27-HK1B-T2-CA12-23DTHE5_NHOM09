package server.logic;

import common.Config;
import common.Message;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import server.network.ClientHandler;

/**
 * Các lệnh SET đã gửi xuống thiết bị và đang chờ ACK. Khóa là mã yêu cầu Hub tự sinh
 * (không dùng id của Client vì id có thể trùng nhau giữa các Client).
 * Quá Config.ACK_TIMEOUT_MS mà không có phản hồi thì gọi timeoutHandler để báo TIMEOUT.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class PendingRequests {

    /** Một lệnh đang chờ thiết bị trả lời. */
    public static final class Pending {
        public final String hubId;           // id của bản tin SET gửi xuống thiết bị
        public final Message clientRequest;  // CMD gốc của Client (để trả lời đúng id)
        public final ClientHandler client;
        public final String deviceId;
        public final String action;
        public final int value;
        public final long createdAt = System.currentTimeMillis();
        private volatile ScheduledFuture<?> timer;

        public Pending(String hubId, Message clientRequest, ClientHandler client,
                String deviceId, String action, int value) {
            this.hubId = hubId;
            this.clientRequest = clientRequest;
            this.client = client;
            this.deviceId = deviceId;
            this.action = action;
            this.value = value;
        }
    }

    private final Map<String, Pending> map = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pending-timeout");
        t.setDaemon(true);
        return t;
    });
    private volatile Consumer<Pending> timeoutHandler;

    /** Hàm được gọi khi một lệnh hết hạn chờ ACK (chạy trên luồng timer). */
    public void setTimeoutHandler(Consumer<Pending> handler) {
        this.timeoutHandler = handler;
    }

    /** Thêm lệnh vào danh sách chờ và đặt hẹn giờ timeout. */
    public void add(final Pending p) {
        map.put(p.hubId, p);
        p.timer = scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                Pending expired = map.remove(p.hubId);
                Consumer<Pending> h = timeoutHandler;
                if (expired != null && h != null) {
                    try {
                        h.accept(expired);
                    } catch (RuntimeException ex) {
                        // giữ cho luồng timer sống
                    }
                }
            }
        }, Config.ACK_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Lấy lệnh ra khỏi danh sách khi nhận được ACK/ERROR. Chỉ thành công nếu đúng id
     * và đúng thiết bị đang chờ. Trả về null nếu không có (quá hạn, id lạ, hoặc sai thiết bị).
     */
    public Pending complete(String hubId, String fromDeviceId) {
        if (hubId == null) {
            return null;
        }
        Pending p = map.get(hubId);
        if (p == null || !p.deviceId.equals(fromDeviceId)) {
            return null;
        }
        if (!map.remove(hubId, p)) {
            return null; // luồng khác (timeout) vừa lấy mất
        }
        if (p.timer != null) {
            p.timer.cancel(false);
        }
        return p;
    }

    /** Lấy hết các lệnh đang chờ của một thiết bị (khi thiết bị mất kết nối). */
    public List<Pending> removeByDevice(String deviceId) {
        List<Pending> result = new ArrayList<>();
        for (Pending p : map.values()) {
            if (p.deviceId.equals(deviceId) && map.remove(p.hubId, p)) {
                if (p.timer != null) {
                    p.timer.cancel(false);
                }
                result.add(p);
            }
        }
        return result;
    }

    public int size() {
        return map.size();
    }

    /** Hủy hết (khi dừng Hub). */
    public void clear() {
        for (Pending p : map.values()) {
            if (p.timer != null) {
                p.timer.cancel(false);
            }
        }
        map.clear();
    }
}
