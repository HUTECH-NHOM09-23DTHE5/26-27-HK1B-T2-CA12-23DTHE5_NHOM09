package device.network;

import common.Config;
import common.DeviceInfo;
import common.ErrorCode;
import common.JsonHelper;
import common.Message;
import common.ProtocolConstants;
import device.model.SimulatedDevice;
import device.model.SimulatedDevice.ApplyResult;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Quan ly ket noi TCP tu thiet bi gia lap den Hub Server:
 * gui REGISTER, nhan SET -> tra ACK/ERROR, nhan PING -> tra PONG.
 *
 * @author Ho ten: Dinh Nguyen Hoang Trang Nha
 *         MSSV: [dien MSSV]
 *         Lop: 23DTHE5
 */
public class DeviceClient {

    /** Callback de day su kien tu luong mang len giao dien Swing. */
    public interface DeviceListener {
        void onLog(String message);
        void onStateChanged(DeviceInfo snapshot);
        void onConnectionChanged(boolean connected, String statusText);
    }

    public static final String DEFAULT_SECRET = "smarthome2026";

    private final SimulatedDevice device;
    private final DeviceListener listener;

    private final Object sendLock = new Object();
    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile BufferedReader in;
    private volatile boolean running;
    private volatile boolean registered;
    private volatile boolean networkLossSimulated;
    private Thread readThread;

    public DeviceClient(SimulatedDevice device, DeviceListener listener) {
        this.device = device;
        this.listener = listener;
    }

    public boolean isConnected() {
        return running && socket != null && !socket.isClosed();
    }

    public boolean isNetworkLossSimulated() {
        return networkLossSimulated;
    }

    /**
     * Bat/tat che do gia lap mat mang:
     * khi bat, thiet bi giu socket nhung bo qua moi goi PING/SET de test TIMEOUT va Heartbeat.
     */
    public void setNetworkLossSimulated(boolean simulated) {
        this.networkLossSimulated = simulated;
        log(simulated
                ? "[GIA LAP MAT MANG] BAT - thiet bi se khong phan hoi SET va PING"
                : "[GIA LAP MAT MANG] TAT - thiet bi hoat dong binh thuong tro lai");
    }

    /** Ket noi toi Hub tren luong rieng de khong lam treo giao dien. */
    public void connect(String host, int port, String secret) {
        if (running) {
            return;
        }
        running = true;
        registered = false;
        networkLossSimulated = false;
        notifyConnection(false, "Dang ket noi...");

        readThread = new Thread(() -> runLoop(host, port, secret), "DeviceClient-" + device.getId());
        readThread.setDaemon(true);
        readThread.start();
    }

    /** Ngat ket noi chu dong. */
    public void disconnect() {
        running = false;
        registered = false;
        networkLossSimulated = false;
        closeSocketQuietly();
    }

    private void runLoop(String host, int port, String secret) {
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), Config.CONNECT_TIMEOUT_MS);
            this.socket = s;
            this.in = new BufferedReader(new InputStreamReader(s.getInputStream(), Config.CHARSET));
            this.out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), Config.CHARSET), true);

            log("Da ket noi TCP toi " + host + ":" + port);
            sendRegister(secret);

            String line;
            while (running && (line = in.readLine()) != null) {
                handleIncomingLine(line);
            }
        } catch (IOException ex) {
            if (running) {
                log("Loi ket noi: " + ex.getMessage());
            }
        } finally {
            running = false;
            registered = false;
            device.setOnline(false);
            closeSocketQuietly();
            notifyState(device.snapshot());
            notifyConnection(false, "Da ngat ket noi");
            log("Ket noi da dong.");
        }
    }

    private void sendRegister(String secret) {
        DeviceInfo snap = device.snapshot();
        Message reg = Message.create(ProtocolConstants.TYPE_REGISTER, snap.getId());
        reg.setTarget(ProtocolConstants.ROLE_HUB);
        reg.put(ProtocolConstants.KEY_ROLE, ProtocolConstants.ROLE_DEVICE);
        reg.put(ProtocolConstants.KEY_SECRET, secret != null ? secret : "");
        reg.put(ProtocolConstants.KEY_DEVICE_ID, snap.getId());
        reg.putObject(ProtocolConstants.KEY_DEVICE, snap);
        send(reg);
        log("-> REGISTER [" + reg.getId() + "] id=" + snap.getId());
    }

    private void handleIncomingLine(String line) {
        Message m = JsonHelper.fromJson(line);
        if (m == null) {
            log("<- Bo qua ban tin JSON khong hop le: " + line);
            return;
        }

        // Xu ly phan hoi cho ban tin REGISTER
        if (!registered) {
            if (m.isType(ProtocolConstants.TYPE_ACK)) {
                registered = true;
                device.setOnline(true);
                log("<- Dang ky thanh cong voi Hub (" + m.getString(ProtocolConstants.KEY_MESSAGE, "OK") + ")");
                notifyState(device.snapshot());
                notifyConnection(true, "Online");
            } else if (m.isType(ProtocolConstants.TYPE_ERROR)) {
                String code = m.getErrorCode();
                String msg = m.getString(ProtocolConstants.KEY_MESSAGE, ErrorCode.describe(code));
                log("<- Dang ky that bai [" + code + "]: " + msg);
                running = false;
                closeSocketQuietly();
            }
            return;
        }

        // Neu dang gia lap mat mang thi im lang bo qua goi tin den
        if (networkLossSimulated) {
            log("<- [BI CHAN - MAT MANG] " + m.getType()
                    + (m.getId() != null ? " [" + m.getId() + "]" : ""));
            return;
        }

        if (m.isType(ProtocolConstants.TYPE_PING)) {
            Message pong = Message.pong(device.getId());
            pong.setTarget(ProtocolConstants.ROLE_HUB);
            send(pong);
            log("<- PING  |  -> PONG");
            return;
        }

        if (m.isType(ProtocolConstants.TYPE_SET)) {
            handleSet(m);
            return;
        }

        log("<- Nhan ban tin khong xu ly: " + m.getType());
    }

    private void handleSet(Message set) {
        String action = set.getAction();
        boolean hasValue = set.has(ProtocolConstants.KEY_VALUE);
        int value = set.getInt(ProtocolConstants.KEY_VALUE, 0);

        log("<- SET [" + set.getId() + "] action=" + action + (hasValue ? ", value=" + value : ""));

        ApplyResult res = device.applyCommand(action, value, hasValue);
        if (res.isOk()) {
            Message ack = Message.ack(set, device.getId());
            ack.put(ProtocolConstants.KEY_MESSAGE, res.getMessage());
            ack.putObject(ProtocolConstants.KEY_DEVICE, res.getSnapshot());
            send(ack);
            log("-> ACK [" + ack.getId() + "] " + res.getMessage());
            notifyState(res.getSnapshot());
        } else {
            Message err = Message.error(set, device.getId(), res.getErrorCode(), res.getMessage());
            send(err);
            log("-> ERROR [" + err.getId() + "] " + res.getErrorCode() + " - " + res.getMessage());
        }
    }

    public boolean send(Message m) {
        synchronized (sendLock) {
            PrintWriter writer = this.out;
            if (writer == null) {
                return false;
            }
            writer.println(JsonHelper.toJson(m));
            return !writer.checkError();
        }
    }

    private void closeSocketQuietly() {
        Socket s = this.socket;
        this.socket = null;
        this.out = null;
        this.in = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // bo qua khi dong socket
            }
        }
    }

    private void log(String text) {
        if (listener != null) {
            listener.onLog(text);
        }
    }

    private void notifyState(DeviceInfo snapshot) {
        if (listener != null) {
            listener.onStateChanged(snapshot);
        }
    }

    private void notifyConnection(boolean connected, String statusText) {
        if (listener != null) {
            listener.onConnectionChanged(connected, statusText);
        }
    }
}