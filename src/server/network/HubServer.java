package server.network;

import common.Config;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import server.logic.MessageRouter;
import server.ui.ServerDashboardFrame;

/**
 * Hub Server: mo ServerSocket, nhan ket noi va giao moi ket noi cho mot luong rieng
 * (ConnectionHandler). Co ham main de chay: mo cua so giam sat va tu dong khoi dong Hub.
 * Cong mac dinh lay tu Config.HUB_PORT; co the doi bang tham so dong lenh: main 9091.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class HubServer {

    private final int port;
    private final MessageRouter router = new MessageRouter();
    private final HeartbeatService heartbeat = new HeartbeatService(router);

    private ServerSocket serverSocket;
    private ExecutorService pool;
    private volatile boolean running = false;

    public HubServer(int port) {
        this.port = port;
    }

    public MessageRouter getRouter() {
        return router;
    }

    public int getPort() {
        return port;
    }

    public boolean isRunning() {
        return running;
    }

    /** Mo cong va bat dau nhan ket noi (khong chan luong goi). Nem IOException neu cong ban. */
    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(port));

        serverSocket = ss;
        pool = Executors.newCachedThreadPool();
        running = true;
        heartbeat.start();

        Thread acceptor = new Thread(() -> acceptLoop(ss), "hub-accept");
        acceptor.setDaemon(true);
        acceptor.start();
        router.log("Hub dang chay tren cong " + port);
    }

    private void acceptLoop(ServerSocket ss) {
        while (running) {
            try {
                Socket s = ss.accept();
                try {
                    s.setTcpNoDelay(true);
                    pool.execute(new ConnectionHandler(s, router));
                } catch (IOException | RuntimeException ex) {
                    router.log("Khong the xu ly ket noi moi: " + ex);
                    try {
                        s.close();
                    } catch (IOException ignored) {
                        // da dong
                    }
                }
            } catch (SocketException ex) {
                if (running) {
                    router.log("Loi accept: " + ex.getMessage());
                }
                return; // ServerSocket da dong
            } catch (IOException ex) {
                router.log("Loi accept: " + ex.getMessage());
            }
        }
    }

    /** Dung Hub: ngung nhan ket noi, dong moi ket noi dang co. Co the start() lai sau do. */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        heartbeat.stop();
        try {
            serverSocket.close();
        } catch (IOException ex) {
            // da dong
        }
        router.shutdown();
        pool.shutdownNow();
        router.log("Hub da dung");
    }

    public static void main(String[] args) {
        int port = Config.HUB_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ex) {
                System.err.println("Cong khong hop le, dung cong mac dinh " + port);
            }
        }
        final HubServer server = new HubServer(port);
        SwingUtilities.invokeLater(() -> {
            // Tao cua so truoc de no nhan duoc cac dong log ngay tu luc khoi dong
            ServerDashboardFrame frame = new ServerDashboardFrame(server);
            frame.setVisible(true);
            try {
                server.start();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(frame,
                        "Khong mo duoc cong " + server.getPort() + ": " + ex.getMessage()
                        + "\nCo the cong dang bi chuong trinh khac su dung.",
                        "Loi khoi dong Hub", JOptionPane.ERROR_MESSAGE);
            }
            frame.refresh();
        });
    }
}
