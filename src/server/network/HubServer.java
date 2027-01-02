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
 * Hub Server: mở ServerSocket, nhận kết nối và giao mỗi kết nối cho một luồng riêng
 * (ConnectionHandler). Có hàm main để chạy: mở cửa sổ giám sát và tự động khởi động Hub.
 * Cổng mặc định lấy từ Config.HUB_PORT; có thể đổi bằng tham số dòng lệnh: main 9091.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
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

    /** Mở cổng và bắt đầu nhận kết nối (không chặn luồng gọi). Ném IOException nếu cổng bận. */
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
        router.log("Hub đang chạy trên cổng " + port);
    }

    private void acceptLoop(ServerSocket ss) {
        while (running) {
            try {
                Socket s = ss.accept();
                try {
                    s.setTcpNoDelay(true);
                    pool.execute(new ConnectionHandler(s, router));
                } catch (IOException | RuntimeException ex) {
                    router.log("Không thể xử lý kết nối mới: " + ex);
                    try {
                        s.close();
                    } catch (IOException ignored) {
                        // đã đóng
                    }
                }
            } catch (SocketException ex) {
                if (running) {
                    router.log("Lỗi accept: " + ex.getMessage());
                }
                return; // ServerSocket đã đóng
            } catch (IOException ex) {
                router.log("Lỗi accept: " + ex.getMessage());
            }
        }
    }

    /** Dừng Hub: ngừng nhận kết nối, đóng mọi kết nối đang có. Có thể start() lại sau do. */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        heartbeat.stop();
        try {
            serverSocket.close();
        } catch (IOException ex) {
            // đã đóng
        }
        router.shutdown();
        pool.shutdownNow();
        router.log("Hub đã dừng");
    }

    public static void main(String[] args) {
        int port = Config.HUB_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ex) {
                System.err.println("Cổng không hợp lệ, dùng cổng mặc định " + port);
            }
        }
        final HubServer server = new HubServer(port);
        SwingUtilities.invokeLater(() -> {
            // Tạo cửa sổ trước để nó nhận được các dòng log ngay từ lúc khởi động
            ServerDashboardFrame frame = new ServerDashboardFrame(server);
            frame.setVisible(true);
            try {
                server.start();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(frame,
                        "Không mở được cổng " + server.getPort() + ": " + ex.getMessage()
                        + "\nCó thể cổng đang bị chương trình khác sử dụng.",
                        "Lỗi khởi động Hub", JOptionPane.ERROR_MESSAGE);
            }
            frame.refresh();
        });
    }
}
