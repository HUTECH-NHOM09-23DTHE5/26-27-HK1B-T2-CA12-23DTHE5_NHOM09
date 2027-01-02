package server.network;

import common.Config;
import common.DeviceInfo;
import common.ErrorCode;
import common.JsonHelper;
import common.Message;
import common.ProtocolConstants;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import server.logic.MessageRouter;

/**
 * Xử lý một kết nối TCP tới Hub: đọc từng dòng JSON, gửi bản tin, và bắt tay.
 * Lúc mới kết nối chưa biết là Client hay Thiết bị, nên bản tin đầu phải là LOGIN (Client)
 * hoặc REGISTER (Thiết bị). Bắt tay thành công thì kết nối được giao cho ClientHandler
 * hoặc DeviceHandler (Session) xử lý các bản tin tiếp theo.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class ConnectionHandler implements Runnable {

    /** Phần xử lý sau khi bắt tay: ClientHandler hoặc DeviceHandler. */
    public interface Session {
        void onMessage(Message m);
        void onDisconnect();
    }

    private static final int HANDSHAKE_TIMEOUT_MS = 10000;
    private static final int MAX_LOGIN_ATTEMPTS = 3;
    private static final String HUB = ProtocolConstants.ROLE_HUB;

    private final Socket socket;
    private final MessageRouter router;
    private final BufferedReader in;
    private final PrintWriter out;
    private final Object writeLock = new Object();
    private final String remote;

    private volatile Session session;
    private volatile boolean closed = false;
    private volatile long lastSeen = System.currentTimeMillis();
    private int loginAttempts = 0;

    public ConnectionHandler(Socket socket, MessageRouter router) throws IOException {
        this.socket = socket;
        this.router = router;
        this.remote = String.valueOf(socket.getRemoteSocketAddress());
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), Config.CHARSET));
        this.out = new PrintWriter(new BufferedWriter(
                new OutputStreamWriter(socket.getOutputStream(), Config.CHARSET)), true);
        // Chưa bắt tay xong mà im lặng quá lâu thì ngắt để không giữ kết nối vô ích
        this.socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
        router.trackConnection(this);
    }

    public String getRemote() {
        return remote;
    }

    /** Thời điểm (ms) nhận được dữ liệu gần nhất từ bên kia. */
    public long getLastSeen() {
        return lastSeen;
    }

    public boolean isClosed() {
        return closed;
    }

    // ================= Vòng đọc =================

    @Override
    public void run() {
        router.log("Kết nối mới từ " + remote);
        try {
            String line;
            while (!closed && (line = in.readLine()) != null) {
                lastSeen = System.currentTimeMillis();
                process(line);
            }
        } catch (SocketTimeoutException ex) {
            router.log("Hết thời gian chờ bắt tay từ " + remote + ", ngắt kết nối");
        } catch (IOException ex) {
            if (!closed) {
                router.log("Mất kết nối với " + remote + ": " + ex.getMessage());
            }
        } finally {
            close();
            Session s = session;
            if (s != null) {
                try {
                    s.onDisconnect();
                } catch (RuntimeException ex) {
                    router.log("Lỗi khi dọn dẹp kết nối " + remote + ": " + ex);
                }
            }
            router.untrackConnection(this);
            router.log("Đóng kết nối " + remote);
        }
    }

    private void process(String line) {
        Message m = JsonHelper.fromJson(line);
        if (m == null) {
            send(Message.error(null, HUB, ErrorCode.BAD_JSON, null));
            return;
        }
        try {
            Session s = session;
            if (s != null) {
                s.onMessage(m);
            } else {
                handshake(m);
            }
        } catch (RuntimeException ex) {
            router.log("Lỗi xử lý bản tin " + m.getType() + " từ " + remote + ": " + ex);
            send(Message.error(m, HUB, ErrorCode.INTERNAL_ERROR, null));
        }
    }

    // ================= Gửi / đóng =================

    /** Gửi 1 bản tin (1 dòng JSON). Trả về false nếu kết nối đã đóng hoặc ghi lỗi. */
    public boolean send(Message m) {
        synchronized (writeLock) {
            if (closed) {
                return false;
            }
            out.println(JsonHelper.toJson(m));
            if (out.checkError()) {
                close();
                return false;
            }
            return true;
        }
    }

    /** Đóng kết nối (gọi nhiều lần vẫn an toàn). Vòng đọc sẽ tự kết thúc và dọn dẹp. */
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            socket.close();
        } catch (IOException ex) {
            // đã đóng
        }
    }

    // ================= Bắt tay =================

    private void handshake(Message m) {
        String type = m.getType();
        if (ProtocolConstants.TYPE_LOGIN.equals(type)) {
            handleLogin(m);
        } else if (ProtocolConstants.TYPE_REGISTER.equals(type)) {
            handleRegister(m);
        } else if (ProtocolConstants.TYPE_PING.equals(type)) {
            send(Message.pong(HUB));
        } else {
            send(Message.error(m, HUB, ErrorCode.NOT_AUTHENTICATED, null));
        }
    }

    private void handleLogin(Message m) {
        String user = m.getString(ProtocolConstants.KEY_USER);
        String pass = m.getString(ProtocolConstants.KEY_PASSWORD);
        if (!router.getAuth().checkLogin(user, pass)) {
            loginAttempts++;
            router.log("Đăng nhập thất bại (" + loginAttempts + "/" + MAX_LOGIN_ATTEMPTS
                    + ") từ " + remote + ", user=" + user);
            send(Message.error(m, HUB, ErrorCode.AUTH_FAILED, null));
            if (loginAttempts >= MAX_LOGIN_ATTEMPTS) {
                close();
            }
            return;
        }
        try {
            socket.setSoTimeout(0);
        } catch (IOException ex) {
            close();
            return;
        }
        ClientHandler client = new ClientHandler(this, router, user);
        session = client;
        router.addClient(client);
        router.log("Client đăng nhập: " + user + " (" + remote + ")");

        Message ack = Message.ack(m, HUB);
        ack.put(ProtocolConstants.KEY_ROLE, ProtocolConstants.ROLE_CLIENT);
        ack.put(ProtocolConstants.KEY_MESSAGE,
                "Đăng nhập thành công (quyền: " + router.getAuth().getRole(user) + ")");
        send(ack);
        router.sendStateSync(client);
    }

    private void handleRegister(Message m) {
        String role = m.getString(ProtocolConstants.KEY_ROLE, "");
        if (ProtocolConstants.ROLE_CLIENT.equals(role)) {
            registerClientAccount(m);
        } else if (ProtocolConstants.ROLE_DEVICE.equals(role)) {
            registerDevice(m);
        } else {
            send(Message.error(m, HUB, ErrorCode.UNKNOWN_TYPE, "Thiếu hoặc sai vai trò (role) khi REGISTER"));
        }
    }

    /** REGISTER role=CLIENT: tạo tài khoản mới, sau đó Client phải LOGIN trên cùng kết nối. */
    private void registerClientAccount(Message m) {
        String user = m.getString(ProtocolConstants.KEY_USER);
        String pass = m.getString(ProtocolConstants.KEY_PASSWORD);
        if (router.getAuth().registerUser(user, pass)) {
            router.log("Tài khoản mới: " + user);
            Message ack = Message.ack(m, HUB);
            ack.put(ProtocolConstants.KEY_MESSAGE, "Đăng ký thành công, hãy đăng nhập");
            send(ack);
        } else {
            send(Message.error(m, HUB, ErrorCode.AUTH_FAILED,
                    "Tên đăng nhập đã tồn tại, có khoảng trắng hoặc mật khẩu dưới 4 ký tự"));
        }
    }

    /** REGISTER role=DEVICE: kiểm tra mã bí mật và thông tin thiết bị, rồi cho online. */
    private void registerDevice(Message m) {
        if (!router.getAuth().checkDeviceSecret(m.getString(ProtocolConstants.KEY_SECRET))) {
            router.log("Thiết bị sai mã bí mật từ " + remote);
            send(Message.error(m, HUB, ErrorCode.AUTH_FAILED, "Sai mã bí mật thiết bị"));
            close();
            return;
        }
        DeviceInfo info = m.getObject(ProtocolConstants.KEY_DEVICE, DeviceInfo.class);
        String problem = validateDevice(info);
        if (problem != null) {
            send(Message.error(m, HUB, ErrorCode.INVALID_VALUE, problem));
            return;
        }
        if (info.getId() == null || info.getId().trim().isEmpty()) {
            info.setId(DeviceInfo.makeId(info.getType(), info.getRoom()));
        }
        if (info.getName() == null || info.getName().trim().isEmpty()) {
            info.setName(info.getId());
        }
        try {
            socket.setSoTimeout(0);
        } catch (IOException ex) {
            close();
            return;
        }
        DeviceHandler device = new DeviceHandler(this, router, info);
        session = device;

        Message ack = Message.ack(m, HUB);
        ack.put(ProtocolConstants.KEY_DEVICE_ID, info.getId());
        ack.put(ProtocolConstants.KEY_MESSAGE, "Đăng ký thiết bị thành công");
        send(ack);
        router.onDeviceRegistered(device);
    }

    /** Trả về mô tả lỗi, hoặc null nếu thông tin thiết bị hợp lệ. */
    private static String validateDevice(DeviceInfo d) {
        if (d == null) {
            return "Thiếu thông tin thiết bị (device)";
        }
        String t = d.getType();
        if (!ProtocolConstants.DEVICE_LIGHT.equals(t) && !ProtocolConstants.DEVICE_FAN.equals(t)
                && !ProtocolConstants.DEVICE_AC.equals(t)) {
            return "Loại thiết bị không hợp lệ (light / fan / ac)";
        }
        if (d.getRoom() == null || d.getRoom().trim().isEmpty()) {
            return "Thiếu phòng của thiết bị";
        }
        return null;
    }
}
