package server.network;

import common.Config;
import common.Message;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import server.logic.DeviceRegistry;
import server.logic.MessageRouter;

/**
 * Heartbeat: mỗi Config.HEARTBEAT_INTERVAL_MS gửi PING cho từng thiết bị online.
 * Thiết bị nào quá Config.HEARTBEAT_TIMEOUT_MS không gửi gì (PONG hoặc bản tin khác)
 * thì bị ngắt kết nối; việc đóng kết nối sẽ kéo theo đánh dấu offline và báo cho các Client.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class HeartbeatService {

    private final MessageRouter router;
    private ScheduledExecutorService scheduler;

    public HeartbeatService(MessageRouter router) {
        this.router = router;
    }

    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "heartbeat");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(this::tick, Config.HEARTBEAT_INTERVAL_MS,
                Config.HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    private void tick() {
        try {
            DeviceRegistry registry = router.getRegistry();
            long now = System.currentTimeMillis();
            for (DeviceHandler d : registry.onlineHandlers()) {
                ConnectionHandler c = d.getConnection();
                long idle = now - c.getLastSeen();
                if (idle > Config.HEARTBEAT_TIMEOUT_MS) {
                    router.log("Heartbeat: " + d.getDeviceId() + " im lặng " + idle
                            + " ms, coi như offline");
                    c.close();
                } else {
                    d.send(Message.ping(common.ProtocolConstants.ROLE_HUB));
                }
            }
        } catch (RuntimeException ex) {
            // không để lỗi bất ngờ làm dừng bộ đếm giờ
            router.log("Heartbeat lỗi: " + ex);
        }
    }
}
