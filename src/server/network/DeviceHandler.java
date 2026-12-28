package server.network;

import common.DeviceInfo;
import common.ErrorCode;
import common.Message;
import common.ProtocolConstants;
import server.logic.MessageRouter;

/**
 * Phien lam viec cua mot thiet bi gia lap da dang ky: nhan ACK/ERROR tra loi lenh SET
 * va chuyen cho MessageRouter, tra loi PING bang PONG.
 * Quy uoc: ACK cua thiet bi nen kem payload "device" (DeviceInfo trang thai moi);
 * neu khong kem, Hub tu suy ra trang thai tu hanh dong da gui.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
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

    /** Gui 1 ban tin (SET, PING...) xuong thiet bi. */
    public boolean send(Message m) {
        return connection.send(m);
    }

    @Override
    public void onMessage(Message m) {
        String type = m.getType();
        if (ProtocolConstants.TYPE_ACK.equals(type) || ProtocolConstants.TYPE_ERROR.equals(type)) {
            router.handleDeviceReply(this, m);
        } else if (ProtocolConstants.TYPE_PONG.equals(type)) {
            // lastSeen da duoc cap nhat o ConnectionHandler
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
