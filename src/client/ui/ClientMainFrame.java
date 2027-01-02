package client.ui;

import client.network.ClientNetwork;
import client.voice.SpeechService;
import common.Config;
import common.DeviceInfo;
import common.ProtocolConstants;
import common.UiTheme;
import common.UiTheme.RoundedPanel;
import common.UiTheme.StatusPill;
import common.UiTheme.StyledButton;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * Giao diện Client điều khiển nhà thông minh theo Linear design system:
 * - Thanh đăng nhập gọn gàng, huy hiệu trạng thái kết nối.
 * - Danh sách thiết bị hiển thị dạng thẻ (card) nhóm theo phòng, có nút BẬT/TẮT ngay trên từng thẻ.
 * - Khung phản hồi thời gian thực và thanh nhập lệnh văn bản/giọng nói phía dưới.
 *
 * @author Họ tên: Nguyễn Thái Phong
 *         MSSV: 2380615004
 *         Lớp: 23DTHE5
 */
public class ClientMainFrame extends JFrame {

    private final JTextField txtHost = new JTextField(Config.DEFAULT_HUB_HOST, 10);
    private final JTextField txtPort = new JTextField(String.valueOf(Config.HUB_PORT), 5);
    private final JTextField txtUser = new JTextField("client1", 8);
    private final JPasswordField txtPass = new JPasswordField("123456", 8);
    private final StyledButton btnLogin = UiTheme.primaryButton("Đăng nhập");
    private final StyledButton btnRegister = UiTheme.ghostButton("Tạo tài khoản");
    private final StyledButton btnLogout = UiTheme.dangerButton("Đăng xuất");
    private final StatusPill statusPill = new StatusPill("● Chưa đăng nhập", UiTheme.TEXT_MUTED, UiTheme.SURFACE);

    private final JTextField txtCommand = new JTextField();
    private final StyledButton btnSend = UiTheme.primaryButton("Gửi lệnh");
    private final StyledButton btnVoice = UiTheme.ghostButton("🎤 Nói");
    private final StyledButton btnOn = UiTheme.successButton("Bật");
    private final StyledButton btnOff = UiTheme.dangerButton("Tắt");

    private final JTextArea txtLog = new JTextArea();
    private final JPanel roomsContainer = new JPanel();
    private final Map<String, DeviceInfo> devices = new LinkedHashMap<>(); // chỉ dùng trên EDT
    private String selectedDeviceId;

    private final SpeechService speech = new SpeechService();
    private ClientNetwork network;

    public ClientMainFrame() {
        super("Smart Home — Điều khiển (Nhóm 09)");
        UiTheme.applyDefaults();
        buildUi();
        setState(false, false);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setPreferredSize(new Dimension(960, 640));
        setMinimumSize(new Dimension(780, 520));
        pack();
        setLocationRelativeTo(null);
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(UiTheme.BG);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        // --- Header & Login card ---
        RoundedPanel topCard = new RoundedPanel(14, UiTheme.SURFACE_ALT, UiTheme.BORDER);
        topCard.setLayout(new BorderLayout(0, 10));
        topCard.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JPanel brandRow = new JPanel(new BorderLayout());
        brandRow.setOpaque(false);
        JLabel lblBrand = new JLabel("Smart Home");
        lblBrand.setFont(UiTheme.FONT_TITLE);
        lblBrand.setForeground(UiTheme.TEXT);
        JLabel lblSub = new JLabel("Nhóm 09 · Điều khiển thiết bị qua mạng");
        lblSub.setFont(UiTheme.FONT_SMALL.deriveFont(12f));
        lblSub.setForeground(UiTheme.TEXT_MUTED);
        JPanel brandText = new JPanel(new GridLayout(2, 1, 0, 1));
        brandText.setOpaque(false);
        brandText.add(lblBrand);
        brandText.add(lblSub);
        brandRow.add(brandText, BorderLayout.WEST);
        brandRow.add(statusPill, BorderLayout.EAST);

        UiTheme.styleTextField(txtHost);
        UiTheme.styleTextField(txtPort);
        UiTheme.styleTextField(txtUser);
        UiTheme.stylePasswordField(txtPass);

        JPanel loginRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        loginRow.setOpaque(false);
        loginRow.add(mutedLabel("IP Hub:"));
        loginRow.add(txtHost);
        loginRow.add(mutedLabel("Cổng:"));
        loginRow.add(txtPort);
        loginRow.add(mutedLabel("Tài khoản:"));
        loginRow.add(txtUser);
        loginRow.add(mutedLabel("Mật khẩu:"));
        loginRow.add(txtPass);
        loginRow.add(btnLogin);
        loginRow.add(btnRegister);
        loginRow.add(btnLogout);

        topCard.add(brandRow, BorderLayout.NORTH);
        topCard.add(loginRow, BorderLayout.SOUTH);

        // --- Center: Room Device Cards (left) + Feedback Feed (right) ---
        roomsContainer.setLayout(new BoxLayout(roomsContainer, BoxLayout.Y_AXIS));
        roomsContainer.setBackground(UiTheme.BG);
        roomsContainer.setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 4));
        JScrollPane cardsScroll = new JScrollPane(roomsContainer);
        UiTheme.styleScrollPane(cardsScroll);
        cardsScroll.getViewport().setBackground(UiTheme.BG);
        cardsScroll.setBorder(null);

        RoundedPanel devicesCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        devicesCard.setLayout(new BorderLayout(0, 8));
        devicesCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        devicesCard.add(UiTheme.sectionLabel("Thiết bị theo phòng"), BorderLayout.NORTH);
        devicesCard.add(cardsScroll, BorderLayout.CENTER);

        UiTheme.styleLogArea(txtLog);
        JScrollPane logScroll = new JScrollPane(txtLog);
        UiTheme.styleScrollPane(logScroll);
        RoundedPanel logCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        logCard.setLayout(new BorderLayout(0, 8));
        logCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        JPanel logHeader = new JPanel(new BorderLayout());
        logHeader.setOpaque(false);
        logHeader.add(UiTheme.sectionLabel("Phản hồi từ Hub"), BorderLayout.WEST);
        StyledButton btnClearLog = UiTheme.ghostButton("Xóa");
        btnClearLog.addActionListener(e -> txtLog.setText(""));
        logHeader.add(btnClearLog, BorderLayout.EAST);
        logCard.add(logHeader, BorderLayout.NORTH);
        logCard.add(logScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, devicesCard, logCard);
        UiTheme.styleSplitPane(split);
        split.setResizeWeight(0.62);

        // --- Bottom command dock ---
        RoundedPanel dock = new RoundedPanel(14, UiTheme.SURFACE_ALT, UiTheme.BORDER);
        dock.setLayout(new BorderLayout(10, 6));
        dock.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));

        JLabel cmdHint = new JLabel("Câu lệnh (vd: \"Bật đèn phòng khách\", \"Bật đèn, quạt và điều hòa phòng khách\", \"Tắt hết thiết bị\")");
        cmdHint.setFont(UiTheme.FONT_SMALL.deriveFont(11.5f));
        cmdHint.setForeground(UiTheme.TEXT_MUTED);

        UiTheme.styleTextField(txtCommand);
        txtCommand.setFont(UiTheme.FONT_BODY.deriveFont(14f));
        txtCommand.setPreferredSize(new Dimension(200, 38));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        actions.add(btnSend);
        actions.add(btnVoice);
        actions.add(btnOn);
        actions.add(btnOff);

        dock.add(cmdHint, BorderLayout.NORTH);
        dock.add(txtCommand, BorderLayout.CENTER);
        dock.add(actions, BorderLayout.EAST);

        root.add(topCard, BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.add(dock, BorderLayout.SOUTH);
        setContentPane(root);

        // --- Sự kiện ---
        btnLogin.addActionListener(e -> connect(false));
        btnRegister.addActionListener(e -> connect(true));
        btnLogout.addActionListener(e -> {
            if (network != null) {
                network.disconnect();
            }
        });
        btnSend.addActionListener(e -> sendText());
        txtCommand.addActionListener(e -> sendText());
        btnVoice.addActionListener(e -> {
            txtCommand.setText("");
            txtCommand.requestFocusInWindow();
            // chờ ô nhập nhận con trỏ xong mới mở Voice Typing
            SwingUtilities.invokeLater(() -> {
                if (!speech.start()) {
                    log("Máy này không hỗ trợ nhập giọng nói (cần Windows).");
                }
            });
        });
        btnOn.addActionListener(e -> quickCommand("Bật"));
        btnOff.addActionListener(e -> quickCommand("Tắt"));

        rebuildRoomCards();
    }

    private static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(UiTheme.TEXT_MUTED);
        l.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD, 11.5f));
        return l;
    }

    // ================= Kết nối =================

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
        if (createAccount && pass.length() < 4) {
            log("Mật khẩu phải có ít nhất 4 ký tự khi tạo tài khoản.");
            return;
        }
        setState(false, true);
        statusPill.setStatus("● Đang kết nối...", UiTheme.WARNING, UiTheme.WARNING_BG);

        network = new ClientNetwork(new ClientNetwork.Listener() {
            @Override
            public void onConnected() {
                SwingUtilities.invokeLater(() -> {
                    setState(true, false);
                    statusPill.setStatus("● Đã đăng nhập: " + user, UiTheme.SUCCESS, UiTheme.SUCCESS_BG);
                });
            }

            @Override
            public void onDisconnected(String reason) {
                SwingUtilities.invokeLater(() -> {
                    setState(false, false);
                    statusPill.setStatus("● Chưa đăng nhập", UiTheme.TEXT_MUTED, UiTheme.SURFACE);
                    devices.clear();
                    selectedDeviceId = null;
                    rebuildRoomCards();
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
                    rebuildRoomCards();
                });
            }

            @Override
            public void onDevice(DeviceInfo d) {
                SwingUtilities.invokeLater(() -> {
                    devices.put(d.getId(), d);
                    rebuildRoomCards();
                });
            }

            @Override
            public void onInfo(String text) {
                SwingUtilities.invokeLater(() -> log(text));
            }
        });
        network.connect(host, port, user, pass, createAccount);
    }

    // ================= Điều khiển =================

    private void sendText() {
        String text = txtCommand.getText().trim();
        if (!text.isEmpty() && network != null && network.sendCommand(text)) {
            log("Bạn: " + text);
            txtCommand.setText("");
        }
    }

    private void sendQuickForDevice(String verb, DeviceInfo d) {
        String type = ProtocolConstants.DEVICE_LIGHT.equals(d.getType()) ? "đèn"
                : ProtocolConstants.DEVICE_FAN.equals(d.getType()) ? "quạt" : "điều hòa";
        String cmdText = verb + " " + type + " " + roomName(d.getRoom()).toLowerCase();
        if (network != null && network.sendCommand(cmdText)) {
            log("Bạn: " + cmdText);
        }
    }

    /** Nút Bật/Tắt cho thiết bị đang chọn trên lưới thẻ. */
    private void quickCommand(String verb) {
        if (selectedDeviceId == null || !devices.containsKey(selectedDeviceId)) {
            log("Hãy bấm chọn một thẻ thiết bị trước.");
            return;
        }
        sendQuickForDevice(verb, devices.get(selectedDeviceId));
    }

    // ================= Vẽ lưới thẻ thiết bị theo phòng =================

    private void rebuildRoomCards() {
        roomsContainer.removeAll();
        if (devices.isEmpty()) {
            JPanel empty = new JPanel(new FlowLayout(FlowLayout.CENTER));
            empty.setOpaque(false);
            empty.setBorder(BorderFactory.createEmptyBorder(40, 10, 40, 10));
            JLabel msg = new JLabel(network == null
                    ? "Đăng nhập để xem và điều khiển thiết bị trong nhà."
                    : "Chưa có thiết bị nào kết nối tới Hub.");
            msg.setForeground(UiTheme.TEXT_MUTED);
            msg.setFont(UiTheme.FONT_BODY);
            empty.add(msg);
            roomsContainer.add(empty);
            roomsContainer.revalidate();
            roomsContainer.repaint();
            return;
        }

        Map<String, List<DeviceInfo>> byRoom = new TreeMap<>();
        for (DeviceInfo d : devices.values()) {
            byRoom.computeIfAbsent(roomName(d.getRoom()), k -> new ArrayList<>()).add(d);
        }

        for (Map.Entry<String, List<DeviceInfo>> entry : byRoom.entrySet()) {
            JLabel roomHeader = new JLabel("  " + entry.getKey().toUpperCase()
                    + "  (" + entry.getValue().size() + ")");
            roomHeader.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD, 11.5f));
            roomHeader.setForeground(UiTheme.ACCENT);
            roomHeader.setAlignmentX(LEFT_ALIGNMENT);
            roomHeader.setBorder(BorderFactory.createEmptyBorder(8, 2, 6, 2));
            roomsContainer.add(roomHeader);

            JPanel grid = new JPanel(new GridLayout(0, 2, 10, 10));
            grid.setOpaque(false);
            grid.setAlignmentX(LEFT_ALIGNMENT);
            grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 10000));
            for (DeviceInfo d : entry.getValue()) {
                grid.add(createDeviceCard(d));
            }
            // Nếu số lẻ, thêm ô trống giữ kích thước thẻ cân đối
            if (entry.getValue().size() % 2 == 1) {
                JPanel spacer = new JPanel();
                spacer.setOpaque(false);
                grid.add(spacer);
            }
            roomsContainer.add(grid);
            roomsContainer.add(Box.createVerticalStrut(6));
        }

        roomsContainer.revalidate();
        roomsContainer.repaint();
    }

    private JPanel createDeviceCard(DeviceInfo d) {
        boolean isSelected = d.getId().equals(selectedDeviceId);
        boolean isOn = d.isOnline() && d.isOn();

        Color fill = UiTheme.SURFACE;
        Color border = isSelected ? UiTheme.ACCENT
                : !d.isOnline() ? new Color(120, 48, 52)
                : UiTheme.BORDER;

        RoundedPanel card = new RoundedPanel(12, fill, border);
        card.setBorderWidth(isSelected ? 2f : 1.2f);
        card.setLayout(new BorderLayout(10, 6));
        card.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.setPreferredSize(new Dimension(220, 96));

        // Icon vector nhỏ
        DeviceBadgeIcon icon = new DeviceBadgeIcon(d.getType(), d.isOnline(), isOn);
        card.add(icon, BorderLayout.WEST);

        // Thông tin thiết bị
        JPanel info = new JPanel(new GridLayout(2, 1, 0, 2));
        info.setOpaque(false);
        JLabel lblName = new JLabel(d.getName());
        lblName.setFont(UiTheme.FONT_BOLD.deriveFont(13.5f));
        lblName.setForeground(UiTheme.TEXT);

        String sub;
        Color subColor;
        if (!d.isOnline()) {
            sub = "● Offline";
            subColor = UiTheme.DANGER;
        } else if (d.isOn()) {
            sub = "● ĐANG BẬT";
            if (ProtocolConstants.DEVICE_AC.equals(d.getType())) {
                sub += " · " + d.getValue() + " °C";
            } else if (ProtocolConstants.DEVICE_FAN.equals(d.getType())) {
                sub += " · Mức " + d.getValue();
            }
            subColor = UiTheme.SUCCESS;
        } else {
            sub = "○ Đang tắt";
            subColor = UiTheme.TEXT_MUTED;
        }
        JLabel lblSub = new JLabel(sub);
        lblSub.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD, 11.5f));
        lblSub.setForeground(subColor);

        info.add(lblName);
        info.add(lblSub);
        card.add(info, BorderLayout.CENTER);

        // Nút bật/tắt nhanh ngay trên thẻ
        String btnLabel = isOn ? "TẮT" : "BẬT";
        StyledButton toggle = isOn ? UiTheme.dangerButton(btnLabel) : UiTheme.successButton(btnLabel);
        toggle.setEnabled(d.isOnline() && network != null);
        toggle.setPreferredSize(new Dimension(64, 30));
        toggle.addActionListener(e -> {
            selectedDeviceId = d.getId();
            sendQuickForDevice(isOn ? "Tắt" : "Bật", d);
        });
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 18));
        right.setOpaque(false);
        right.add(toggle);
        card.add(right, BorderLayout.EAST);

        MouseAdapter selectListener = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                selectedDeviceId = d.getId();
                rebuildRoomCards();
            }
        };
        card.addMouseListener(selectListener);
        info.addMouseListener(selectListener);
        return card;
    }

    /** Vẽ huy hiệu tròn đặc trưng cho Đèn / Quạt / Điều hòa bằng Graphics2D. */
    private static class DeviceBadgeIcon extends JComponent {
        private final String type;
        private final boolean online;
        private final boolean on;

        DeviceBadgeIcon(String type, boolean online, boolean on) {
            this.type = type;
            this.online = online;
            this.on = on;
            setPreferredSize(new Dimension(42, 42));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int s = 38;
            int ox = (getWidth() - s) / 2;
            int oy = (getHeight() - s) / 2;

            Color accent = !online ? UiTheme.DANGER
                    : on ? UiTheme.ACCENT
                    : UiTheme.TEXT_MUTED;
            g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 40));
            g2.fillOval(ox, oy, s, s);
            g2.setColor(accent);
            g2.drawOval(ox, oy, s, s);

            String glyph = ProtocolConstants.DEVICE_LIGHT.equals(type) ? "Đ"
                    : ProtocolConstants.DEVICE_FAN.equals(type) ? "Q" : "ĐH";
            g2.setFont(new Font(UiTheme.FONT_NAME, Font.BOLD, glyph.length() > 1 ? 13 : 16));
            java.awt.FontMetrics fm = g2.getFontMetrics();
            int tx = ox + (s - fm.stringWidth(glyph)) / 2;
            int ty = oy + (s - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(glyph, tx, ty);
            g2.dispose();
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
        rebuildRoomCards();
    }

    private void log(String text) {
        txtLog.append("[" + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "] " + text + "\n");
        txtLog.setCaretPosition(txtLog.getDocument().getLength());
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientMainFrame().setVisible(true));
    }
}
