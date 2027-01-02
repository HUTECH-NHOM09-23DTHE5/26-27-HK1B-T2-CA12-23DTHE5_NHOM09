package server.network;

import common.DeviceInfo;
import common.ErrorCode;
import common.Message;
import common.ProtocolConstants;
import server.logic.MessageRouter;

/**
 * Phiên làm việc của một thiết bị giả lập đã đăng ký: nhận ACK/ERROR trả lời lệnh SET
 * và chuyển cho MessageRouter, trả lời PING bằng PONG.
 * Quy ước: ACK của thiết bị nên kèm payload "device" (DeviceInfo trạng thái mới);
 * nếu không kèm, Hub tự suy ra trạng thái từ hành động đã gửi.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class DeviceHandler implements ConnectionHandler.Session {

    private final ConnectionHandler connection;
    private final MessageRouter router;
    private final DeviceInfo info;

    public DeviceHandler(ConnectionHandler connection, MessageRouter router, DeviceInfo info) {
        this.connection = connection;
        this.router = router;
        this.info = info;
    }

    public String getDeviceId() {
        return info.getId();
    }

    public DeviceInfo getInfo() {
        return info;
    }

    public ConnectionHandler getConnection() {
        return connection;
    }

    /** Gửi 1 bản tin (SET, PING...) xuống thiết bị. */
    public boolean send(Message m) {
        return connection.send(m);
    }

    @Override
    public void onMessage(Message m) {
        String type = m.getType();
        if (ProtocolConstants.TYPE_ACK.equals(type) || ProtocolConstants.TYPE_ERROR.equals(type)) {
            router.handleDeviceReply(this, m);
        } else if (ProtocolConstants.TYPE_PONG.equals(type)) {
            // lastSeen đã được cập nhật ở ConnectionHandler
        } else if (ProtocolConstants.TYPE_PING.equals(type)) {
            send(Message.pong(ProtocolConstants.ROLE_HUB));
        } else {
            send(Message.error(m, ProtocolConstants.ROLE_HUB, ErrorCode.UNKNOWN_TYPE, null));
        }
    }

    @Override
    public void onDisconnect() {
        router.onDeviceDisconnected(this);
    }
}
