package client.ui;

import client.network.ClientNetwork;
import client.voice.SpeechService;
import common.Config;
import common.DeviceInfo;
import common.ProtocolConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;

/**
 * Giao dien Client: dang nhap, nhap lenh van ban/giong noi, xem thiet bi theo phong.
 *
 * @author Ho ten: Thai Phong [dien day du]
 *         MSSV: [dien MSSV]
 *         Lop: 23DTHE5
 */
public class ClientMainFrame extends JFrame {

    private final JTextField txtHost = new JTextField(Config.DEFAULT_HUB_HOST, 10);
    private final JTextField txtPort = new JTextField(String.valueOf(Config.HUB_PORT), 5);
    private final JTextField txtUser = new JTextField("client1", 8);
    private final JPasswordField txtPass = new JPasswordField("123456", 8);
    private final JButton btnLogin = new JButton("Đăng nhập");
    private final JButton btnRegister = new JButton("Tạo tài khoản");
    private final JButton btnLogout = new JButton("Đăng xuất");
    private final JTextField txtCommand = new JTextField();
    private final JButton btnSend = new JButton("Gửi");
    private final JButton btnVoice = new JButton("🎤 Nói");
    private final JButton btnOn = new JButton("Bật");
    private final JButton btnOff = new JButton("Tắt");
    private final JTextArea txtLog = new JTextArea();
    private final JLabel lblStatus = new JLabel("Chưa đăng nhập");

    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("Nhà của tôi");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(root);
    private final JTree tree = new JTree(treeModel);
    private final Map<String, DeviceInfo> devices = new LinkedHashMap<>(); // chi dung tren EDT

    private final SpeechService speech = new SpeechService();
    private ClientNetwork network;

    /** Nut la cua cay thiet bi. */
    private static final class Leaf {
        final DeviceInfo d;

        Leaf(DeviceInfo d) {
            this.d = d;
        }

        @Override
        public String toString() {
            String state = !d.isOnline() ? "offline" : d.isOn() ? "ĐANG BẬT" : "đang tắt";
            if (d.isOnline() && d.isOn()) {
                if (ProtocolConstants.DEVICE_AC.equals(d.getType())) {
                    state += ", " + d.getValue() + " °C";
                } else if (ProtocolConstants.DEVICE_FAN.equals(d.getType())) {
                    state += ", mức " + d.getValue();
                }
            }
            return d.getName() + " — " + state;
        }
    }

    public ClientMainFrame() {
        super("Smart Home - Điều khiển (Nhóm 09)");

        JPanel login = new JPanel(new FlowLayout(FlowLayout.LEFT));
        login.add(new JLabel("IP Hub:"));
        login.add(txtHost);
        login.add(new JLabel("Cổng:"));
        login.add(txtPort);
        login.add(new JLabel("Tài khoản:"));
        login.add(txtUser);
        login.add(new JLabel("Mật khẩu:"));
        login.add(txtPass);
        JPanel loginButtons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        loginButtons.add(btnLogin);
        loginButtons.add(btnRegister);
        loginButtons.add(btnLogout);
        loginButtons.add(lblStatus);
        JPanel top = new JPanel(new GridLayout(2, 1));
        top.add(login);
        top.add(loginButtons);

        txtLog.setEditable(false);
        txtLog.setLineWrap(true);
        txtLog.setWrapStyleWord(true);
        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setBorder(BorderFactory.createTitledBorder("Thiết bị theo phòng"));
        JScrollPane logScroll = new JScrollPane(txtLog);
        logScroll.setBorder(BorderFactory.createTitledBorder("Phản hồi"));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeScroll, logScroll);
        split.setDividerLocation(320);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actions.add(btnSend);
        actions.add(btnVoice);
        actions.add(btnOn);
        actions.add(btnOff);
        JPanel bottom = new JPanel(new BorderLayout(6, 0));
        bottom.setBorder(BorderFactory.createTitledBorder("Câu lệnh (vd: Bật đèn phòng khách)"));
        bottom.add(txtCommand, BorderLayout.CENTER);
        bottom.add(actions, BorderLayout.EAST);

        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        btnLogin.addActionListener(e -> connect(false));
        btnRegister.addActionListener(e -> connect(true));
        btnLogout.addActionListener(e -> network.disconnect());
        btnSend.addActionListener(e -> sendText());
        txtCommand.addActionListener(e -> sendText());
        btnVoice.addActionListener(e -> {
            txtCommand.setText("");
            txtCommand.requestFocusInWindow();
            // cho o nhap nhan con tro xong moi mo Voice Typing
            SwingUtilities.invokeLater(() -> {
                if (!speech.start()) {
                    log("Máy này không hỗ trợ nhập giọng nói (cần Windows).");
                }
            });
        });
        btnOn.addActionListener(e -> quickCommand("Bật"));
        btnOff.addActionListener(e -> quickCommand("Tắt"));

        setState(false, false);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setPreferredSize(new Dimension(820, 540));
        pack();
        setLocationRelativeTo(null);
    }

    private void connect(boolean createAccount) {
        String host = txtHost.getText().trim();
        String user = txtUser.getText().trim();
        String pass = new String(txtPass.getPassword());
        int port;
        try {
            port = Integer.parseInt(txtPort.getText().trim());
        } catch (NumberFormatException ex) {
            port = -1;
        }
        if (host.isEmpty() || user.isEmpty() || pass.isEmpty() || port < 1 || port > 65535) {
            log("Hãy nhập đủ IP, cổng, tài khoản và mật khẩu hợp lệ.");
            return;
        }
        setState(false, true);
        lblStatus.setText("Đang kết nối...");
        network = new ClientNetwork(new ClientNetwork.Listener() {
            @Override
            public void onConnected() {
                SwingUtilities.invokeLater(() -> {
                    setState(true, false);
                    lblStatus.setText("Đã đăng nhập: " + user);
                });
            }

            @Override
            public void onDisconnected(String reason) {
                SwingUtilities.invokeLater(() -> {
                    setState(false, false);
                    lblStatus.setText("Chưa đăng nhập");
                    devices.clear();
                    rebuildTree();
                    log(reason);
                });
            }

            @Override
            public void onDevices(List<DeviceInfo> list) {
                SwingUtilities.invokeLater(() -> {
                    devices.clear();
                    for (DeviceInfo d : list) {
                        devices.put(d.getId(), d);
                    }
                    rebuildTree();
                });
            }

            @Override
            public void onDevice(DeviceInfo d) {
                SwingUtilities.invokeLater(() -> {
                    devices.put(d.getId(), d);
                    rebuildTree();
                });
            }

            @Override
            public void onInfo(String text) {
                SwingUtilities.invokeLater(() -> log(text));
            }
        });
        network.connect(host, port, user, pass, createAccount);
    }

    private void sendText() {
        String text = txtCommand.getText().trim();
        if (!text.isEmpty() && network != null && network.sendCommand(text)) {
            log("Bạn: " + text);
            txtCommand.setText("");
        }
    }

    /** Nut Bat/Tat cho thiet bi dang chon tren cay. */
    private void quickCommand(String verb) {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (node == null || !(node.getUserObject() instanceof Leaf)) {
            log("Hãy chọn một thiết bị trên danh sách.");
            return;
        }
        DeviceInfo d = ((Leaf) node.getUserObject()).d;
        String type = ProtocolConstants.DEVICE_LIGHT.equals(d.getType()) ? "đèn"
                : ProtocolConstants.DEVICE_FAN.equals(d.getType()) ? "quạt" : "điều hòa";
        txtCommand.setText(verb + " " + type + " " + roomName(d.getRoom()).toLowerCase());
        sendText();
    }

    private void rebuildTree() {
        DefaultMutableTreeNode selected = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        String selectedId = selected != null && selected.getUserObject() instanceof Leaf
                ? ((Leaf) selected.getUserObject()).d.getId() : null;

        Map<String, DefaultMutableTreeNode> rooms = new TreeMap<>();
        DefaultMutableTreeNode toSelect = null;
        for (DeviceInfo d : devices.values()) {
            DefaultMutableTreeNode leaf = new DefaultMutableTreeNode(new Leaf(d));
            rooms.computeIfAbsent(roomName(d.getRoom()), DefaultMutableTreeNode::new).add(leaf);
            if (d.getId().equals(selectedId)) {
                toSelect = leaf;
            }
        }
        root.removeAllChildren();
        rooms.values().forEach(root::add);
        treeModel.reload();
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
        if (toSelect != null) {
            tree.setSelectionPath(new javax.swing.tree.TreePath(toSelect.getPath()));
        }
    }

    private static String roomName(String room) {
        switch (String.valueOf(room)) {
            case "living_room": return "Phòng khách";
            case "bedroom":     return "Phòng ngủ";
            case "kitchen":     return "Phòng bếp";
            case "bathroom":    return "Phòng tắm";
            default:            return String.valueOf(room);
        }
    }

    private void setState(boolean connected, boolean connecting) {
        boolean idle = !connected && !connecting;
        for (JComponent c : new JComponent[] {txtHost, txtPort, txtUser, txtPass, btnLogin, btnRegister}) {
            c.setEnabled(idle);
        }
        btnLogout.setEnabled(!idle);
        for (JComponent c : new JComponent[] {txtCommand, btnSend, btnVoice, btnOn, btnOff}) {
            c.setEnabled(connected);
        }
    }

    private void log(String text) {
        txtLog.append("[" + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "] " + text + "\n");
        txtLog.setCaretPosition(txtLog.getDocument().getLength());
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientMainFrame().setVisible(true));
    }
}
