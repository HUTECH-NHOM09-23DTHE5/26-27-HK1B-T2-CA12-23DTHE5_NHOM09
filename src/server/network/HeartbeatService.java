package server.network;

import common.Config;
import common.Message;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import server.logic.DeviceRegistry;
import server.logic.MessageRouter;

/**
 * Heartbeat: moi Config.HEARTBEAT_INTERVAL_MS gui PING cho tung thiet bi online.
 * Thiet bi nao qua Config.HEARTBEAT_TIMEOUT_MS khong gui gi (PONG hoac ban tin khac)
 * thi bi ngat ket noi; viec dong ket noi se keo theo danh dau offline va bao cho cac Client.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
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
                    router.log("Heartbeat: " + d.getDeviceId() + " im lang " + idle
                            + " ms, coi nhu offline");
                    c.close();
                } else {
                    d.send(Message.ping(common.ProtocolConstants.ROLE_HUB));
                }
            }
        } catch (RuntimeException ex) {
            // khong de loi bat ngo lam dung bo dem gio
            router.log("Heartbeat loi: " + ex);
        }
    }
}
