package server.logic;

import common.DeviceInfo;
import common.ErrorCode;
import common.Message;
import common.ProtocolConstants;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;
import server.logic.CommandParser.ParsedCommand;
import server.logic.PendingRequests.Pending;
import server.network.ClientHandler;
import server.network.ConnectionHandler;
import server.network.DeviceHandler;

/**
 * Trung tam xu ly cua Hub: nhan CMD tu Client -> phan tich -> chon thiet bi -> gui SET,
 * nhan ACK/ERROR tu thiet bi -> tra ket qua cho Client va phat UPDATE cho cac Client khac.
 * Dong thoi la noi giu cac thanh phan dung chung (registry, auth, pending), danh sach Client
 * dang ket noi va ghi log cho cua so giam sat.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class MessageRouter {

    private static final String HUB = ProtocolConstants.ROLE_HUB;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final DeviceRegistry registry = new DeviceRegistry();
    private final AuthService auth = new AuthService();
    private final PendingRequests pending = new PendingRequests();

    private final Set<ClientHandler> clients = new CopyOnWriteArraySet<>();
    private final Set<ConnectionHandler> connections = ConcurrentHashMap.newKeySet();

    private final List<Consumer<String>> logListeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

    public MessageRouter() {
        pending.setTimeoutHandler(this::onTimeout);
        registry.addListener(this::fireChanged);
    }

    // ================= Thanh phan dung chung =================

    public DeviceRegistry getRegistry() { return registry; }
    public AuthService getAuth() { return auth; }
    public PendingRequests getPending() { return pending; }
    public int getClientCount() { return clients.size(); }

    // ================= Log va thong bao thay doi (cho giao dien) =================

    public void addLogListener(Consumer<String> listener) {
        logListeners.add(listener);
    }

    /** Duoc goi khi danh sach thiet bi hoac so Client thay doi (co the o luong bat ky). */
    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    private void fireChanged() {
        for (Runnable r : changeListeners) {
            try {
                r.run();
            } catch (RuntimeException ex) {
                // bo qua loi cua giao dien
            }
        }
    }

    public void log(String msg) {
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] " + msg;
        System.out.println(line);
        for (Consumer<String> l : logListeners) {
            try {
                l.accept(line);
            } catch (RuntimeException ex) {
                // bo qua loi cua giao dien
            }
        }
    }

    // ================= Quan ly ket noi =================

    public void trackConnection(ConnectionHandler c) {
        connections.add(c);
    }

    public void untrackConnection(ConnectionHandler c) {
        connections.remove(c);
    }

    public void addClient(ClientHandler c) {
        clients.add(c);
        fireChanged();
    }

    public void removeClient(ClientHandler c) {
        if (clients.remove(c)) {
            fireChanged();
        }
    }

    /** Dong moi ket noi va huy cac lenh dang cho (khi dung Hub). */
    public void shutdown() {
        for (ConnectionHandler c : new ArrayList<>(connections)) {
            c.close();
        }
        pending.clear();
    }

    // ================= Client: dang nhap xong =================

    /** Gui toan bo danh sach thiet bi cho Client vua dang nhap. */
    public void sendStateSync(ClientHandler client) {
        Message m = Message.create(ProtocolConstants.TYPE_STATE_SYNC, HUB);
        m.setTarget(client.getUsername());
        m.putObject(ProtocolConstants.KEY_DEVICES, registry.snapshot());
        client.send(m);
    }

    // ================= Client gui lenh =================

    public void handleCommand(ClientHandler client, Message cmd) {
        String text = cmd.getString(ProtocolConstants.KEY_TEXT, "");
        log("CMD [" + cmd.getId() + "] tu " + client.getUsername() + ": \"" + text + "\"");

        ParsedCommand pc = CommandParser.parse(text);
        if (!pc.isOk()) {
            replyError(client, cmd, pc.getErrorCode(), pc.getErrorText());
            return;
        }

        List<DeviceInfo> matches = registry.find(pc.getDeviceType(), pc.getRoom());
        if (matches.isEmpty()) {
            replyError(client, cmd, ErrorCode.DEVICE_NOT_FOUND, "Khong tim thay thiet bi phu hop voi cau lenh");
            return;
        }

        if (ProtocolConstants.ACTION_QUERY.equals(pc.getAction())) {
            replyQuery(client, cmd, matches);
            return;
        }

        if (matches.size() > 1) {
            StringBuilder names = new StringBuilder();
            for (DeviceInfo d : matches) {
                if (names.length() > 0) {
                    names.append(", ");
                }
                names.append(d.getName());
            }
            replyError(client, cmd, ErrorCode.PARSE_FAILED,
                    "Co nhieu thiet bi phu hop, hay noi ro phong: " + names);
            return;
        }

        DeviceInfo target = matches.get(0);
        DeviceHandler handler = registry.getHandler(target.getId());
        if (!target.isOnline() || handler == null) {
            replyError(client, cmd, ErrorCode.DEVICE_OFFLINE, target.getName() + " dang offline");
            return;
        }

        int value = pc.hasValue() ? pc.getValue() : 0;
        Message set = Message.create(ProtocolConstants.TYPE_SET, HUB);
        set.setTarget(target.getId());
        set.setAction(pc.getAction());
        set.put(ProtocolConstants.KEY_TEXT, text);
        if (ProtocolConstants.ACTION_SET_VALUE.equals(pc.getAction())) {
            set.put(ProtocolConstants.KEY_VALUE, value);
        }

        // Phai them vao danh sach cho TRUOC khi gui, vi ACK co the ve rat nhanh.
        pending.add(new Pending(set.getId(), cmd, client, target.getId(), pc.getAction(), value));
        log("SET [" + set.getId() + "] -> " + target.getId() + " " + pc.getAction()
                + (pc.hasValue() ? " " + value : ""));

        if (!handler.send(set)) {
            Pending p = pending.complete(set.getId(), target.getId());
            if (p != null) {
                replyError(client, cmd, ErrorCode.DEVICE_OFFLINE, "Khong gui duoc lenh den " + target.getName());
            }
        }
    }

    /** Hanh dong QUERY: Hub tu tra loi tu danh sach thiet bi, khong can hoi thiet bi. */
    private void replyQuery(ClientHandler client, Message cmd, List<DeviceInfo> matches) {
        StringBuilder sb = new StringBuilder();
        List<DeviceInfo> copies = new ArrayList<>();
        for (DeviceInfo d : matches) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(describeState(d));
            copies.add(d.copy());
        }
        Message ack = Message.ack(cmd, HUB);
        ack.setAction(ProtocolConstants.ACTION_QUERY);
        ack.put(ProtocolConstants.KEY_MESSAGE, sb.toString());
        ack.putObject(ProtocolConstants.KEY_DEVICES, copies);
        client.send(ack);
        log("QUERY [" + cmd.getId() + "] -> " + sb);
    }

    // ================= Thiet bi tra loi =================

    public void handleDeviceReply(DeviceHandler device, Message m) {
        Pending p = pending.complete(m.getId(), device.getDeviceId());
        if (p == null) {
            log("Bo qua " + m.getType() + " [" + m.getId() + "] tu " + device.getDeviceId()
                    + " (khong co lenh dang cho, co the da het han)");
            return;
        }

        if (m.isType(ProtocolConstants.TYPE_ERROR)) {
            String code = m.getErrorCode() != null ? m.getErrorCode() : ErrorCode.INTERNAL_ERROR;
            String text = m.getString(ProtocolConstants.KEY_MESSAGE, ErrorCode.describe(code));
            log("ERROR [" + m.getId() + "] tu " + p.deviceId + ": " + code + " - " + text);
            replyError(p.client, p.clientRequest, code, text);
            return;
        }

        // ACK: uu tien trang thai thiet bi bao ve; neu khong co thi suy ra tu hanh dong da gui
        DeviceInfo reported = m.getObject(ProtocolConstants.KEY_DEVICE, DeviceInfo.class);
        if (reported != null) {
            registry.updateState(p.deviceId, reported.isOn(), reported.getValue());
        } else {
            registry.applyAction(p.deviceId, p.action, p.value);
        }
        DeviceInfo info = registry.get(p.deviceId);
        long ms = System.currentTimeMillis() - p.createdAt;
        log("ACK [" + m.getId() + "] tu " + p.deviceId + " (" + ms + " ms)");

        Message ack = Message.ack(p.clientRequest, HUB);
        ack.setAction(p.action);
        ack.put(ProtocolConstants.KEY_MESSAGE, resultText(info, p.action, p.value));
        if (info != null) {
            ack.putObject(ProtocolConstants.KEY_DEVICE, info.copy());
        }
        p.client.send(ack);

        if (info != null) {
            broadcastUpdate(info, p.client);
        }
    }

    private void onTimeout(Pending p) {
        log("TIMEOUT [" + p.hubId + "]: " + p.deviceId + " khong tra ACK");
        replyError(p.client, p.clientRequest, ErrorCode.TIMEOUT, null);
    }

    // ================= Thiet bi ket noi / mat ket noi =================

    public void onDeviceRegistered(DeviceHandler device) {
        DeviceInfo info = device.getInfo();
        DeviceHandler old = registry.register(info, device);
        if (old != null) {
            log("Thiet bi " + info.getId() + " ket noi lai, dong ket noi cu");
            old.getConnection().close();
        }
        log("Thiet bi online: " + info);
        broadcastUpdate(info, null);
    }

    public void onDeviceDisconnected(DeviceHandler device) {
        String id = device.getDeviceId();
        if (!registry.markOffline(id, device)) {
            return; // ket noi cu da bi thay the, thiet bi van dang online o ket noi moi
        }
        log("Thiet bi offline: " + id);

        for (Pending p : pending.removeByDevice(id)) {
            replyError(p.client, p.clientRequest, ErrorCode.DEVICE_OFFLINE,
                    "Thiet bi mat ket noi khi dang xu ly lenh");
        }
        DeviceInfo info = registry.get(id);
        if (info != null) {
            broadcastUpdate(info, null);
        }
    }

    // ================= Gui cho Client =================

    private void replyError(ClientHandler client, Message request, String code, String text) {
        String shown = text != null ? text : ErrorCode.describe(code);
        log("ERROR [" + request.getId() + "] -> " + client.getUsername() + ": " + code + " - " + shown);
        client.send(Message.error(request, HUB, code, shown));
    }

    /** Phat UPDATE (trang thai 1 thiet bi) cho moi Client, tru except (co the null). */
    public void broadcastUpdate(DeviceInfo info, ClientHandler except) {
        Message u = Message.create(ProtocolConstants.TYPE_UPDATE, HUB);
        u.setTarget("ALL");
        u.putObject(ProtocolConstants.KEY_DEVICE, info.copy());
        for (ClientHandler c : clients) {
            if (c != except) {
                c.send(u);
            }
        }
    }

    // ================= Van ban phan hoi =================

    private static String resultText(DeviceInfo d, String action, int value) {
        String name = d != null ? d.getName() : "thiet bi";
        if (ProtocolConstants.ACTION_ON.equals(action)) {
            return "Da bat " + name;
        }
        if (ProtocolConstants.ACTION_OFF.equals(action)) {
            return "Da tat " + name;
        }
        if (d != null && ProtocolConstants.DEVICE_AC.equals(d.getType())) {
            return "Da dat " + name + " o " + value + " do C";
        }
        return "Da dat " + name + " o toc do " + value;
    }

    private static String describeState(DeviceInfo d) {
        if (!d.isOnline()) {
            return d.getName() + ": offline";
        }
        if (!d.isOn()) {
            return d.getName() + ": dang tat";
        }
        String s = d.getName() + ": dang bat";
        if (ProtocolConstants.DEVICE_AC.equals(d.getType())) {
            s += ", " + d.getValue() + " do C";
        } else if (ProtocolConstants.DEVICE_FAN.equals(d.getType())) {
            s += ", toc do " + d.getValue();
        }
        return s;
    }
}
