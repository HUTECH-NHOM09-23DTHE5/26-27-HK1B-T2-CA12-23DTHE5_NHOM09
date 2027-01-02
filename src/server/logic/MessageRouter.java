package server.logic;

import common.DeviceInfo;
import common.ErrorCode;
import common.Message;
import common.ProtocolConstants;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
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
 * Trung tâm xử lý của Hub: nhận CMD từ Client -> phân tích -> chọn thiết bị -> gửi SET,
 * nhận ACK/ERROR từ thiết bị -> trả kết quả cho Client và phát UPDATE cho các Client khác.
 * Đồng thời là nơi giữ các thành phần dùng chung (registry, auth, pending), danh sách Client
 * đang kết nối và ghi log cho cửa sổ giám sát.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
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

    // ================= Thành phần dùng chung =================

    public DeviceRegistry getRegistry() { return registry; }
    public AuthService getAuth() { return auth; }
    public PendingRequests getPending() { return pending; }
    public int getClientCount() { return clients.size(); }

    // ================= Log và thông báo thay đổi (cho giao diện) =================

    public void addLogListener(Consumer<String> listener) {
        logListeners.add(listener);
    }

    /** Được gọi khi danh sách thiết bị hoặc số Client thay đổi (có thể ở luồng bất kỳ). */
    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    private void fireChanged() {
        for (Runnable r : changeListeners) {
            try {
                r.run();
            } catch (RuntimeException ex) {
                // bỏ qua lỗi của giao diện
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
                // bỏ qua lỗi của giao diện
            }
        }
    }

    // ================= Quản lý kết nối =================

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

    /** Đóng mọi kết nối và hủy các lệnh đang chờ (khi dừng Hub). */
    public void shutdown() {
        for (ConnectionHandler c : new ArrayList<>(connections)) {
            c.close();
        }
        pending.clear();
    }

    // ================= Client: đăng nhập xong =================

    /** Gửi toàn bộ danh sách thiết bị cho Client vừa đăng nhập. */
    public void sendStateSync(ClientHandler client) {
        Message m = Message.create(ProtocolConstants.TYPE_STATE_SYNC, HUB);
        m.setTarget(client.getUsername());
        m.putObject(ProtocolConstants.KEY_DEVICES, registry.snapshot());
        client.send(m);
    }

    // ================= Client gửi lệnh =================

    public void handleCommand(ClientHandler client, Message cmd) {
        String text = cmd.getString(ProtocolConstants.KEY_TEXT, "");
        log("CMD [" + cmd.getId() + "] từ " + client.getUsername() + ": \"" + text + "\"");

        List<ParsedCommand> commands = CommandParser.parseAll(text);
        if (commands.isEmpty()) {
            replyError(client, cmd, ErrorCode.PARSE_FAILED, "Câu lệnh rỗng");
            return;
        }

        // Nếu chỉ có 1 lệnh, giữ thông báo lỗi rõ ràng như cũ; nhiều lệnh thì gửi từng thiết bị.
        Set<String> sentDeviceIds = new HashSet<>();
        for (ParsedCommand pc : commands) {
            if (!pc.isOk()) {
                replyError(client, cmd, pc.getErrorCode(), pc.getErrorText());
                continue;
            }

            List<DeviceInfo> matches = registry.find(pc.getDeviceType(), pc.getRoom());
            if (matches.isEmpty()) {
                replyError(client, cmd, ErrorCode.DEVICE_NOT_FOUND,
                        "Không tìm thấy thiết bị phù hợp với câu lệnh");
                continue;
            }

            if (ProtocolConstants.ACTION_QUERY.equals(pc.getAction())) {
                replyQuery(client, cmd, matches);
                continue;
            }

            // Kiểm tra quyền theo vai trò (ADMIN / USER / GUEST) trước khi gửi SET
            AuthService.AuthDecision cmdDecision = auth.authorize(
                    client.getUsername(), pc.getAction(), pc.getRoom(), pc.getDeviceType(), pc.isTargetAll());
            if (!cmdDecision.isAllowed()) {
                replyError(client, cmd, cmdDecision.getErrorCode(), cmdDecision.getReason());
                continue;
            }

            if (matches.size() > 1 && !pc.isTargetAll()) {
                StringBuilder names = new StringBuilder();
                for (DeviceInfo d : matches) {
                    if (names.length() > 0) {
                        names.append(", ");
                    }
                    names.append(d.getName());
                }
                replyError(client, cmd, ErrorCode.PARSE_FAILED,
                        "Có nhiều thiết bị phù hợp, hãy nói rõ phòng: " + names);
                continue;
            }

            for (DeviceInfo target : matches) {
                AuthService.AuthDecision devDecision = auth.authorize(
                        client.getUsername(), pc.getAction(), target.getRoom(), target.getType(), false);
                if (!devDecision.isAllowed()) {
                    replyError(client, cmd, devDecision.getErrorCode(), devDecision.getReason());
                    continue;
                }
                if (!sentDeviceIds.add(target.getId())) {
                    continue; // tránh gửi trùng cùng 1 thiết bị trong cùng 1 câu lệnh
                }
                sendSetToDevice(client, cmd, text, pc, target);
            }
        }
    }

    private void sendSetToDevice(ClientHandler client, Message cmd, String text,
            ParsedCommand pc, DeviceInfo target) {
        DeviceHandler handler = registry.getHandler(target.getId());
        if (!target.isOnline() || handler == null) {
            replyError(client, cmd, ErrorCode.DEVICE_OFFLINE, target.getName() + " đang offline");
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

        // Phải thêm vào danh sách chờ TRƯỚC khi gửi, vì ACK có thể về rất nhanh.
        pending.add(new Pending(set.getId(), cmd, client, target.getId(), pc.getAction(), value));
        log("SET [" + set.getId() + "] -> " + target.getId() + " " + pc.getAction()
                + (pc.hasValue() ? " " + value : ""));

        if (!handler.send(set)) {
            Pending p = pending.complete(set.getId(), target.getId());
            if (p != null) {
                replyError(client, cmd, ErrorCode.DEVICE_OFFLINE,
                        "Không gửi được lệnh đến " + target.getName());
            }
        }
    }

    /** Hành động QUERY: Hub tự trả lời từ danh sách thiết bị, không cần hỏi thiết bị. */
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

    // ================= Thiết bị trả lời =================

    public void handleDeviceReply(DeviceHandler device, Message m) {
        Pending p = pending.complete(m.getId(), device.getDeviceId());
        if (p == null) {
            log("Bỏ qua " + m.getType() + " [" + m.getId() + "] từ " + device.getDeviceId()
                    + " (không có lệnh đang chờ, có thể đã hết hạn)");
            return;
        }

        if (m.isType(ProtocolConstants.TYPE_ERROR)) {
            String code = m.getErrorCode() != null ? m.getErrorCode() : ErrorCode.INTERNAL_ERROR;
            String text = m.getString(ProtocolConstants.KEY_MESSAGE, ErrorCode.describe(code));
            log("ERROR [" + m.getId() + "] từ " + p.deviceId + ": " + code + " - " + text);
            replyError(p.client, p.clientRequest, code, text);
            return;
        }

        // ACK: ưu tiên trạng thái thiết bị báo về; nếu không có thì suy ra từ hành động đã gửi
        DeviceInfo reported = m.getObject(ProtocolConstants.KEY_DEVICE, DeviceInfo.class);
        if (reported != null) {
            registry.updateState(p.deviceId, reported.isOn(), reported.getValue());
        } else {
            registry.applyAction(p.deviceId, p.action, p.value);
        }
        DeviceInfo info = registry.get(p.deviceId);
        long ms = System.currentTimeMillis() - p.createdAt;
        log("ACK [" + m.getId() + "] từ " + p.deviceId + " (" + ms + " ms)");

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
        log("TIMEOUT [" + p.hubId + "]: " + p.deviceId + " không trả ACK");
        replyError(p.client, p.clientRequest, ErrorCode.TIMEOUT, null);
    }

    // ================= Thiết bị kết nối / mất kết nối =================

    public void onDeviceRegistered(DeviceHandler device) {
        DeviceInfo info = device.getInfo();
        DeviceHandler old = registry.register(info, device);
        if (old != null) {
            log("Thiết bị " + info.getId() + " kết nối lại, đóng kết nối cũ");
            old.getConnection().close();
        }
        log("Thiết bị online: " + info);
        broadcastUpdate(info, null);
    }

    public void onDeviceDisconnected(DeviceHandler device) {
        String id = device.getDeviceId();
        if (!registry.markOffline(id, device)) {
            return; // kết nối cũ đã bị thay thế, thiết bị vẫn đang online ở kết nối mới
        }
        log("Thiết bị offline: " + id);

        for (Pending p : pending.removeByDevice(id)) {
            replyError(p.client, p.clientRequest, ErrorCode.DEVICE_OFFLINE,
                    "Thiết bị mất kết nối khi đang xử lý lệnh");
        }
        DeviceInfo info = registry.get(id);
        if (info != null) {
            broadcastUpdate(info, null);
        }
    }

    // ================= Gửi cho Client =================

    private void replyError(ClientHandler client, Message request, String code, String text) {
        String shown = text != null ? text : ErrorCode.describe(code);
        log("ERROR [" + request.getId() + "] -> " + client.getUsername() + ": " + code + " - " + shown);
        client.send(Message.error(request, HUB, code, shown));
    }

    /** Phát UPDATE (trạng thái 1 thiết bị) cho mọi Client, trừ except (có thể null). */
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

    // ================= Văn bản phản hồi =================

    private static String resultText(DeviceInfo d, String action, int value) {
        String name = d != null ? d.getName() : "thiết bị";
        if (ProtocolConstants.ACTION_ON.equals(action)) {
            return "Đã bật " + name;
        }
        if (ProtocolConstants.ACTION_OFF.equals(action)) {
            return "Đã tắt " + name;
        }
        if (d != null && ProtocolConstants.DEVICE_AC.equals(d.getType())) {
            return "Đã đặt " + name + " ở " + value + " độ C";
        }
        return "Đã đặt " + name + " ở tốc độ " + value;
    }

    private static String describeState(DeviceInfo d) {
        if (!d.isOnline()) {
            return d.getName() + ": offline";
        }
        if (!d.isOn()) {
            return d.getName() + ": đang tắt";
        }
        String s = d.getName() + ": đang bật";
        if (ProtocolConstants.DEVICE_AC.equals(d.getType())) {
            s += ", " + d.getValue() + " độ C";
        } else if (ProtocolConstants.DEVICE_FAN.equals(d.getType())) {
            s += ", tốc độ " + d.getValue();
        }
        return s;
    }
}
