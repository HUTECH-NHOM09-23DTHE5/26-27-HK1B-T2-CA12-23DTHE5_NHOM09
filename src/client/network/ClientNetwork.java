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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Mot phien ket noi TCP tu Client toi Hub (dung 1 lan; ket noi lai thi tao doi tuong moi).
 * Moi callback cua Listener chay tren luong mang, giao dien phai tu dung invokeLater.
 *
 * @author Ho ten: Thai Phong [dien day du]
 *         MSSV: [dien MSSV]
 *         Lop: 23DTHE5
 */
public class ClientNetwork {

    public interface Listener {
        void onConnected();
        void onDisconnected(String reason);
        void onDevices(java.util.List<DeviceInfo> devices); // STATE_SYNC: toan bo danh sach
        void onDevice(DeviceInfo device);                   // trang thai 1 thiet bi
        void onInfo(String text);
    }

    private final Listener listener;
    private final Socket socket = new Socket();
    private PrintWriter out;
    private volatile boolean loggedIn;
    private volatile boolean closedByUser;
    private String username;

    /** Cac CMD dang cho Hub tra loi: id -> cau lenh. */
    private final Map<String, String> waiting = new ConcurrentHashMap<>();
    /** Gui ban tin, PING va hen gio deu chay o day de khong lam treo giao dien. */
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "client-worker");
        t.setDaemon(true);
        return t;
    });

    public ClientNetwork(Listener listener) {
        this.listener = listener;
    }

    /** Ket noi va dang nhap. createAccount = true thi tao tai khoan truoc roi dang nhap. */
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
            // Client PING moi 5 giay, nen 15 giay khong nhan gi la mat ket noi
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
            // Hub khong gui UPDATE cho chinh nguoi ra lenh, nen phai cap nhat tu ACK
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

    /** Gui cau lenh van ban. Tra ve false neu chua dang nhap. */
    public boolean sendCommand(String text) {
        if (!loggedIn) {
            return false;
        }
        Message cmd = Message.cmd(username, text);
        waiting.put(cmd.getId(), text);
        sendAsync(cmd);
        // Du phong khi Hub khong tra loi: cho lau hon timeout ACK cua Hub 2 giay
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
            closeSocket(); // luong doc se thoat va bao mat ket noi
        }
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // da dong
        }
    }

    private static Message account(String type, String user, String password) {
        Message m = Message.create(type, user);
        m.setTarget(ProtocolConstants.ROLE_HUB);
        m.put(ProtocolConstants.KEY_USER, user);
        m.put(ProtocolConstants.KEY_PASSWORD, password);
        return m;
    }

    private static String errorText(Message m) {
        if (m == null) {
            return "Hub trả lời không hợp lệ";
        }
        return m.getString(ProtocolConstants.KEY_MESSAGE, ErrorCode.describe(m.getErrorCode()));
    }
}
