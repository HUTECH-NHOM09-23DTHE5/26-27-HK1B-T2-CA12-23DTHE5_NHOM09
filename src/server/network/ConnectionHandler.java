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
 * Xu ly mot ket noi TCP toi Hub: doc tung dong JSON, gui ban tin, va bat tay.
 * Luc moi ket noi chua biet la Client hay Thiet bi, nen ban tin dau phai la LOGIN (Client)
 * hoac REGISTER (Thiet bi). Bat tay thanh cong thi ket noi duoc giao cho ClientHandler
 * hoac DeviceHandler (Session) xu ly cac ban tin tiep theo.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class ConnectionHandler implements Runnable {

    /** Phan xu ly sau khi bat tay: ClientHandler hoac DeviceHandler. */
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
        // Chua bat tay xong ma im lang qua lau thi ngat de khong giu ket noi vo ich
        this.socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
        router.trackConnection(this);
    }

    public String getRemote() {
        return remote;
    }

    /** Thoi diem (ms) nhan duoc du lieu gan nhat tu ben kia. */
    public long getLastSeen() {
        return lastSeen;
    }

    public boolean isClosed() {
        return closed;
    }

    // ================= Vong doc =================

    @Override
    public void run() {
        router.log("Ket noi moi tu " + remote);
        try {
            String line;
            while (!closed && (line = in.readLine()) != null) {
                lastSeen = System.currentTimeMillis();
                process(line);
            }
        } catch (SocketTimeoutException ex) {
            router.log("Het thoi gian cho bat tay tu " + remote + ", ngat ket noi");
        } catch (IOException ex) {
            if (!closed) {
                router.log("Mat ket noi voi " + remote + ": " + ex.getMessage());
            }
        } finally {
            close();
            Session s = session;
            if (s != null) {
                try {
                    s.onDisconnect();
                } catch (RuntimeException ex) {
                    router.log("Loi khi don dep ket noi " + remote + ": " + ex);
                }
            }
            router.untrackConnection(this);
            router.log("Dong ket noi " + remote);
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
            router.log("Loi xu ly ban tin " + m.getType() + " tu " + remote + ": " + ex);
            send(Message.error(m, HUB, ErrorCode.INTERNAL_ERROR, null));
        }
    }

    // ================= Gui / dong =================

    /** Gui 1 ban tin (1 dong JSON). Tra ve false neu ket noi da dong hoac ghi loi. */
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

    /** Dong ket noi (goi nhieu lan van an toan). Vong doc se tu ket thuc va don dep. */
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            socket.close();
        } catch (IOException ex) {
            // da dong
        }
    }

    // ================= Bat tay =================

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
            router.log("Dang nhap that bai (" + loginAttempts + "/" + MAX_LOGIN_ATTEMPTS
                    + ") tu " + remote + ", user=" + user);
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
        router.log("Client dang nhap: " + user + " (" + remote + ")");

        Message ack = Message.ack(m, HUB);
        ack.put(ProtocolConstants.KEY_ROLE, ProtocolConstants.ROLE_CLIENT);
        ack.put(ProtocolConstants.KEY_MESSAGE, "Dang nhap thanh cong");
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
            send(Message.error(m, HUB, ErrorCode.UNKNOWN_TYPE, "Thieu hoac sai vai tro (role) khi REGISTER"));
        }
    }

    /** REGISTER role=CLIENT: tao tai khoan moi, sau do Client phai LOGIN tren cung ket noi. */
    private void registerClientAccount(Message m) {
        String user = m.getString(ProtocolConstants.KEY_USER);
        String pass = m.getString(ProtocolConstants.KEY_PASSWORD);
        if (router.getAuth().registerUser(user, pass)) {
            router.log("Tai khoan moi: " + user);
            Message ack = Message.ack(m, HUB);
            ack.put(ProtocolConstants.KEY_MESSAGE, "Dang ky thanh cong, hay dang nhap");
            send(ack);
        } else {
            send(Message.error(m, HUB, ErrorCode.AUTH_FAILED,
                    "Ten dang nhap da ton tai, co khoang trang hoac mat khau duoi 4 ky tu"));
        }
    }

    /** REGISTER role=DEVICE: kiem tra ma bi mat va thong tin thiet bi, roi cho online. */
    private void registerDevice(Message m) {
        if (!router.getAuth().checkDeviceSecret(m.getString(ProtocolConstants.KEY_SECRET))) {
            router.log("Thiet bi sai ma bi mat tu " + remote);
            send(Message.error(m, HUB, ErrorCode.AUTH_FAILED, "Sai ma bi mat thiet bi"));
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
        ack.put(ProtocolConstants.KEY_MESSAGE, "Dang ky thiet bi thanh cong");
        send(ack);
        router.onDeviceRegistered(device);
    }

    /** Tra ve mo ta loi, hoac null neu thong tin thiet bi hop le. */
    private static String validateDevice(DeviceInfo d) {
        if (d == null) {
            return "Thieu thong tin thiet bi (device)";
        }
        String t = d.getType();
        if (!ProtocolConstants.DEVICE_LIGHT.equals(t) && !ProtocolConstants.DEVICE_FAN.equals(t)
                && !ProtocolConstants.DEVICE_AC.equals(t)) {
            return "Loai thiet bi khong hop le (light / fan / ac)";
        }
        if (d.getRoom() == null || d.getRoom().trim().isEmpty()) {
            return "Thieu phong cua thiet bi";
        }
        return null;
    }
}
