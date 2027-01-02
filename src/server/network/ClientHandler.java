package server.network;

import common.ErrorCode;
import common.Message;
import common.ProtocolConstants;
import server.logic.MessageRouter;

/**
 * Phiên làm việc của một Client đã đăng nhập: nhận CMD và chuyển cho MessageRouter,
 * trả lời PING, từ chối các loại bản tin không hợp lệ.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class ClientHandler implements ConnectionHandler.Session {

    private final ConnectionHandler connection;
    private final MessageRouter router;
    private final String username;

    public ClientHandler(ConnectionHandler connection, MessageRouter router, String username) {
        this.connection = connection;
        this.router = router;
        this.username = username;
    }

    public String getUsername() {
        return username;
    }

    public ConnectionHandler getConnection() {
        return connection;
    }

    /** Gửi 1 bản tin tới Client này. */
    public boolean send(Message m) {
        return connection.send(m);
    }

    @Override
    public void onMessage(Message m) {
        String type = m.getType();
        if (ProtocolConstants.TYPE_CMD.equals(type)) {
            router.handleCommand(this, m);
        } else if (ProtocolConstants.TYPE_PING.equals(type)) {
            send(Message.pong(ProtocolConstants.ROLE_HUB));
        } else if (ProtocolConstants.TYPE_PONG.equals(type)) {
            // lastSeen đã được cập nhật ở ConnectionHandler
        } else if (ProtocolConstants.TYPE_LOGIN.equals(type) || ProtocolConstants.TYPE_REGISTER.equals(type)) {
            send(Message.error(m, ProtocolConstants.ROLE_HUB, ErrorCode.UNKNOWN_TYPE,
                    "Kết nối này đã đăng nhập rồi"));
        } else {
            send(Message.error(m, ProtocolConstants.ROLE_HUB, ErrorCode.UNKNOWN_TYPE, null));
        }
    }

    @Override
    public void onDisconnect() {
        router.removeClient(this);
        router.log("Client rời đi: " + username + " (" + connection.getRemote() + ")");
    }
}
