package server.network;

import common.ErrorCode;
import common.Message;
import common.ProtocolConstants;
import server.logic.MessageRouter;

/**
 * Phien lam viec cua mot Client da dang nhap: nhan CMD va chuyen cho MessageRouter,
 * tra loi PING, tu choi cac loai ban tin khong hop le.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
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

    /** Gui 1 ban tin toi Client nay. */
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
            // lastSeen da duoc cap nhat o ConnectionHandler
        } else if (ProtocolConstants.TYPE_LOGIN.equals(type) || ProtocolConstants.TYPE_REGISTER.equals(type)) {
            send(Message.error(m, ProtocolConstants.ROLE_HUB, ErrorCode.UNKNOWN_TYPE,
                    "Ket noi nay da dang nhap roi"));
        } else {
            send(Message.error(m, ProtocolConstants.ROLE_HUB, ErrorCode.UNKNOWN_TYPE, null));
        }
    }

    @Override
    public void onDisconnect() {
        router.removeClient(this);
        router.log("Client roi di: " + username + " (" + connection.getRemote() + ")");
    }
}
