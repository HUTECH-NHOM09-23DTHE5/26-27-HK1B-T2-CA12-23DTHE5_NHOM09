package client.network;

import common.Config;
import common.DeviceInfo;
import common.ErrorCode;
import common.JsonHelper;
import common.Message;
import common.ProtocolConstants;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Một phiên kết nối TCP từ Client tới Hub (dùng 1 lần; kết nối lại thì tạo đối tượng mới).
 * Mọi callback của Listener chạy trên luồng mạng, giao diện phải tự dùng invokeLater.
 *
 * @author Họ tên: Nguyễn Thái Phong
 *         MSSV: 2380615004
 *         Lớp: 23DTHE5
 */
public class ClientNetwork {

    public interface Listener {
        void onConnected();
        void onDisconnected(String reason);
        void onDevices(java.util.List<DeviceInfo> devices); // STATE_SYNC: toàn bộ danh sách
        void onDevice(DeviceInfo device);                   // trạng thái 1 thiết bị
        void onInfo(String text);
    }

    private final Listener listener;
    private final Socket socket = new Socket();
    private PrintWriter out;
    private volatile boolean loggedIn;
    private volatile boolean closedByUser;
    private String username;

    /** Các CMD đang chờ Hub trả lời: id -> câu lệnh. */
    private final Map<String, String> waiting = new ConcurrentHashMap<>();
    /** Gửi bản tin, PING và hẹn giờ đều chạy ở đây để không làm treo giao diện. */
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "client-worker");
        t.setDaemon(true);
        return t;
    });

    public ClientNetwork(Listener listener) {
        this.listener = listener;
    }

    /** Kết nối và đăng nhập. createAccount = true thì tạo tài khoản trước rồi đăng nhập. */
    public void connect(String host, int port, String user, String password, boolean createAccount) {
        this.username = user;
        Thread t = new Thread(() -> run(host, port, user, password, createAccount), "client-reader");
        t.setDaemon(true);
        t.start();
    }

    private void run(String host, int port, String user, String password, boolean createAccount) {
        String reason = "Hub đã đóng kết nối";
        try {
            socket.connect(new InetSocketAddress(host, port), Config.CONNECT_TIMEOUT_MS);
            // Client PING mỗi 5 giây, nên 15 giây không nhận gì là mất kết nối
            socket.setSoTimeout(Config.HEARTBEAT_TIMEOUT_MS);
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), Config.CHARSET));
            synchronized (this) {
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), Config.CHARSET), true);
            }

            if (createAccount) {
                Message reg = account(ProtocolConstants.TYPE_REGISTER, user, password);
                reg.put(ProtocolConstants.KEY_ROLE, ProtocolConstants.ROLE_CLIENT);
                send(reg);
                Message reply = JsonHelper.fromJson(in.readLine());
                if (reply == null || !reply.isType(ProtocolConstants.TYPE_ACK)) {
                    reason = errorText(reply);
                    return;
                }
                listener.onInfo("Tạo tài khoản thành công: " + user);
            }
            send(account(ProtocolConstants.TYPE_LOGIN, user, password));

            String line;
            while ((line = in.readLine()) != null) {
                Message m = JsonHelper.fromJson(line);
                if (m == null) {
                    continue;
                }
                if (!loggedIn) {
                    if (!m.isType(ProtocolConstants.TYPE_ACK)) {
                        if (m.isType(ProtocolConstants.TYPE_ERROR)) {
                            reason = errorText(m);
                            return;
                        }
                        handle(m);
                        continue;
                    }
                    loggedIn = true;
                    worker.scheduleWithFixedDelay(() -> send(Message.ping(username)),
                            Config.HEARTBEAT_INTERVAL_MS, Config.HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);
                    listener.onConnected();
                } else {
                    handle(m);
                }
            }
        } catch (IOException ex) {
            reason = "Lỗi kết nối: " + ex.getMessage();
        } finally {
            loggedIn = false;
            worker.shutdownNow();
            closeSocket();
            if (!waiting.isEmpty()) {
                listener.onInfo(waiting.size() + " lệnh chưa có phản hồi, hãy kiểm tra lại thiết bị.");
                waiting.clear();
            }
            listener.onDisconnected(closedByUser ? "Đã đăng xuất" : reason);
        }
    }

    private void handle(Message m) {
        String type = m.getType();
        if (ProtocolConstants.TYPE_STATE_SYNC.equals(type)) {
            listener.onDevices(JsonHelper.getDeviceList(m));
        } else if (ProtocolConstants.TYPE_UPDATE.equals(type)) {
            publish(m.getObject(ProtocolConstants.KEY_DEVICE, DeviceInfo.class));
        } else if (ProtocolConstants.TYPE_ACK.equals(type)) {
            waiting.remove(String.valueOf(m.getId()));
            listener.onInfo("✔ " + m.getString(ProtocolConstants.KEY_MESSAGE, "Thành công"));
            // Hub không gửi UPDATE cho chính người ra lệnh, nên phải cập nhật từ ACK
            publish(m.getObject(ProtocolConstants.KEY_DEVICE, DeviceInfo.class));
            for (DeviceInfo d : JsonHelper.getDeviceList(m)) {
                publish(d);
            }
        } else if (ProtocolConstants.TYPE_ERROR.equals(type)) {
            waiting.remove(String.valueOf(m.getId()));
            listener.onInfo("✘ " + errorText(m));
        } else if (ProtocolConstants.TYPE_PING.equals(type)) {
            sendAsync(Message.pong(username));
        }
    }

    private void publish(DeviceInfo d) {
        if (d != null && d.getId() != null) {
            listener.onDevice(d);
        }
    }

    /** Gửi câu lệnh văn bản. Trả về false nếu chưa đăng nhập. */
    public boolean sendCommand(String text) {
        if (!loggedIn) {
            return false;
        }
        Message cmd = Message.cmd(username, text);
        waiting.put(cmd.getId(), text);
        sendAsync(cmd);
        // Dự phòng khi Hub không trả lời: chờ lâu hơn timeout ACK của Hub 2 giây
        worker.schedule(() -> {
            if (waiting.remove(cmd.getId()) != null) {
                listener.onInfo("✘ Hub không phản hồi lệnh: " + text);
            }
        }, Config.ACK_TIMEOUT_MS + 2000, TimeUnit.MILLISECONDS);
        return true;
    }

    public void disconnect() {
        closedByUser = true;
        closeSocket();
    }

    private void sendAsync(Message m) {
        if (!worker.isShutdown()) {
            worker.execute(() -> send(m));
        }
    }

    private synchronized void send(Message m) {
        if (out == null) {
            return;
        }
        out.println(JsonHelper.toJson(m));
        if (out.checkError()) {
            closeSocket(); // luồng đọc sẽ thoát và báo mất kết nối
        }
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // đã đóng
        }
    }

    private static Message account(String type, String user, String password) {
        Message m = Message.create(type, user);
        m.setTarget(ProtocolConstants.ROLE_HUB);
        m.put(ProtocolConstants.KEY_USER, user);
        // Băm SHA-256 trước khi gửi để mật khẩu gốc không truyền dạng rõ qua TCP
        m.put(ProtocolConstants.KEY_PASSWORD, "sha256:" + sha256Hex(password));
        return m;
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Thiếu thuật toán SHA-256", ex);
        }
    }

    private static String errorText(Message m) {
        if (m == null) {
            return "Hub trả lời không hợp lệ";
        }
        return m.getString(ProtocolConstants.KEY_MESSAGE, ErrorCode.describe(m.getErrorCode()));
    }
}
