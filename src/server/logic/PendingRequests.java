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
 * Cac lenh SET da gui xuong thiet bi va dang cho ACK. Khoa la ma yeu cau Hub tu sinh
 * (khong dung id cua Client vi id co the trung nhau giua cac Client).
 * Qua Config.ACK_TIMEOUT_MS ma khong co phan hoi thi goi timeoutHandler de bao TIMEOUT.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class PendingRequests {

    /** Mot lenh dang cho thiet bi tra loi. */
    public static final class Pending {
        public final String hubId;           // id cua ban tin SET gui xuong thiet bi
        public final Message clientRequest;  // CMD goc cua Client (de tra loi dung id)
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

    /** Ham duoc goi khi mot lenh het han cho ACK (chay tren luong timer). */
    public void setTimeoutHandler(Consumer<Pending> handler) {
        this.timeoutHandler = handler;
    }

    /** Them lenh vao danh sach cho va dat hen gio timeout. */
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
                        // giu cho luong timer song
                    }
                }
            }
        }, Config.ACK_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Lay lenh ra khoi danh sach khi nhan duoc ACK/ERROR. Chi thanh cong neu dung id
     * va dung thiet bi dang cho. Tra ve null neu khong co (qua han, id la, hoac sai thiet bi).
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
            return null; // luong khac (timeout) vua lay mat
        }
        if (p.timer != null) {
            p.timer.cancel(false);
        }
        return p;
    }

    /** Lay het cac lenh dang cho cua mot thiet bi (khi thiet bi mat ket noi). */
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

    /** Huy het (khi dung Hub). */
    public void clear() {
        for (Pending p : map.values()) {
            if (p.timer != null) {
                p.timer.cancel(false);
            }
        }
        map.clear();
    }
}
