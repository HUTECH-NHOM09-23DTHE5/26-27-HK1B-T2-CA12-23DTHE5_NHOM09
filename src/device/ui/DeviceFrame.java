package device.ui;

import common.Config;
import common.DeviceInfo;
import common.ProtocolConstants;
import common.UiTheme;
import common.UiTheme.RoundedPanel;
import common.UiTheme.StatusPill;
import common.UiTheme.StyledButton;
import device.model.SimulatedDevice;
import device.network.DeviceClient;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * Cửa sổ giả lập thiết bị IoT (đèn / quạt / điều hòa) kết nối tới Hub Server.
 * Có thể chạy nhiều lần bằng Run File (Shift+F6) để mô phỏng nhiều thiết bị cùng lúc.
 *
 * @author Họ tên: Đinh Nguyễn Hoàng Trang Nhã
 *         MSSV: 2380614696
 *         Lớp: 23DTHE5
 */
public class DeviceFrame extends JFrame implements DeviceClient.DeviceListener {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LOG_CHARS = 300000;
    private static final int TRIM_LOG_CHARS = 100000;

    private static final class OptionItem {
        final String code;
        final String label;

        OptionItem(String code, String label) {
            this.code = code;
            this.label = label;
        }

        @Override
        public String toString() {
            return label + " (" + code + ")";
        }
    }

    private final JComboBox<OptionItem> cboType = new JComboBox<>(new OptionItem[] {
        new OptionItem(ProtocolConstants.DEVICE_LIGHT, "Đèn"),
        new OptionItem(ProtocolConstants.DEVICE_FAN, "Quạt"),
        new OptionItem(ProtocolConstants.DEVICE_AC, "Điều hòa")
    });

    private final JComboBox<OptionItem> cboRoom = new JComboBox<>(new OptionItem[] {
        new OptionItem("living_room", "Phòng khách"),
        new OptionItem("bedroom", "Phòng ngủ"),
        new OptionItem("kitchen", "Phòng bếp"),
        new OptionItem("bathroom", "Phòng tắm")
    });

    private final JTextField txtName = new JTextField(18);
    private final JTextField txtHost = new JTextField(Config.DEFAULT_HUB_HOST, 12);
    private final JTextField txtPort = new JTextField(String.valueOf(Config.HUB_PORT), 6);
    private final JTextField txtSecret = new JTextField(DeviceClient.DEFAULT_SECRET, 12);

    private final StyledButton btnConnect = UiTheme.successButton("Kết nối");
    private final StyledButton btnDisconnect = UiTheme.dangerButton("Ngắt kết nối");
    private final JToggleButton btnDropNet = new JToggleButton("Giả lập mất mạng");
    private final StyledButton btnClearLog = UiTheme.ghostButton("Xóa nhật ký");

    private final StatusPill connPill = new StatusPill("● Offline", UiTheme.DANGER, UiTheme.DANGER_BG);
    private final RoundedPanel stateCard = new RoundedPanel(16, UiTheme.SURFACE, UiTheme.BORDER);
    private final DeviceOrbView orbView = new DeviceOrbView();
    private final JLabel lblDeviceHeader = new JLabel("Chưa kết nối", SwingConstants.CENTER);
    private final JLabel lblPowerState = new JLabel("ĐANG TẮT (OFF)", SwingConstants.CENTER);
    private final JLabel lblValueState = new JLabel("Chọn loại thiết bị & phòng rồi bấm Kết nối", SwingConstants.CENTER);

    private final JTextArea txtLog = new JTextArea(9, 48);

    private SimulatedDevice device;
    private DeviceClient client;

    public DeviceFrame() {
        super("Smart Home — Thiết bị IoT giả lập (Nhóm 09)");
        UiTheme.applyDefaults();
        initUi();
        updateDefaultName();
        setUiConnectionState(false, false);

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (client != null) {
                    client.disconnect();
                }
            }
        });
        pack();
        setMinimumSize(new Dimension(620, 620));
        setLocationByPlatform(true);
    }

    private void initUi() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(UiTheme.BG);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        // --- Header ---
        RoundedPanel header = new RoundedPanel(14, UiTheme.SURFACE_ALT, UiTheme.BORDER);
        header.setLayout(new BorderLayout());
        header.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 1));
        titleBox.setOpaque(false);
        JLabel title = new JLabel("Thiết bị IoT giả lập");
        title.setFont(UiTheme.FONT_TITLE.deriveFont(16f));
        title.setForeground(UiTheme.TEXT);
        JLabel sub = new JLabel("Mô phỏng cảm biến & chấp hành TCP/JSON");
        sub.setFont(UiTheme.FONT_SMALL.deriveFont(11.5f));
        sub.setForeground(UiTheme.TEXT_MUTED);
        titleBox.add(title);
        titleBox.add(sub);
        header.add(titleBox, BorderLayout.WEST);
        header.add(connPill, BorderLayout.EAST);

        // --- Cấu hình ---
        UiTheme.styleComboBox(cboType);
        UiTheme.styleComboBox(cboRoom);
        UiTheme.styleTextField(txtName);
        UiTheme.styleTextField(txtHost);
        UiTheme.styleTextField(txtPort);
        UiTheme.styleTextField(txtSecret);
        UiTheme.styleToggleButton(btnDropNet);

        RoundedPanel configCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        configCard.setLayout(new BorderLayout(0, 8));
        configCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        JPanel configGrid = new JPanel(new GridBagLayout());
        configGrid.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 6, 4, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        configGrid.add(mutedLabel("Loại thiết bị:"), g);
        g.gridx = 1; g.weightx = 0.5;
        configGrid.add(cboType, g);
        g.gridx = 2; g.weightx = 0;
        configGrid.add(mutedLabel("Phòng:"), g);
        g.gridx = 3; g.weightx = 0.5;
        configGrid.add(cboRoom, g);

        g.gridx = 0; g.gridy = 1; g.weightx = 0;
        configGrid.add(mutedLabel("Tên hiển thị:"), g);
        g.gridx = 1; g.gridwidth = 3; g.weightx = 1.0;
        configGrid.add(txtName, g);
        g.gridwidth = 1;

        g.gridx = 0; g.gridy = 2; g.weightx = 0;
        configGrid.add(mutedLabel("IP Hub:"), g);
        g.gridx = 1; g.weightx = 0.5;
        configGrid.add(txtHost, g);
        g.gridx = 2; g.weightx = 0;
        configGrid.add(mutedLabel("Cổng:"), g);
        g.gridx = 3; g.weightx = 0.5;
        configGrid.add(txtPort, g);

        g.gridx = 0; g.gridy = 3; g.weightx = 0;
        configGrid.add(mutedLabel("Mã bí mật:"), g);
        g.gridx = 1; g.gridwidth = 3; g.weightx = 1.0;
        configGrid.add(txtSecret, g);
        g.gridwidth = 1;

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 2));
        btnRow.setOpaque(false);
        btnRow.add(btnConnect);
        btnRow.add(btnDisconnect);
        btnRow.add(btnDropNet);
        btnRow.add(btnClearLog);

        configCard.add(configGrid, BorderLayout.CENTER);
        configCard.add(btnRow, BorderLayout.SOUTH);

        JPanel topStack = new JPanel(new BorderLayout(0, 10));
        topStack.setOpaque(false);
        topStack.add(header, BorderLayout.NORTH);
        topStack.add(configCard, BorderLayout.CENTER);

        // --- Hero trạng thái thiết bị ---
        stateCard.setBorderWidth(2f);
        stateCard.setLayout(new BorderLayout(0, 6));
        stateCard.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

        lblDeviceHeader.setFont(UiTheme.FONT_SECTION.deriveFont(15f));
        lblDeviceHeader.setForeground(UiTheme.TEXT_MUTED);
        lblPowerState.setFont(new Font(UiTheme.FONT_NAME, Font.BOLD, 28));
        lblPowerState.setForeground(UiTheme.TEXT);
        lblValueState.setFont(UiTheme.FONT_BODY.deriveFont(14f));
        lblValueState.setForeground(UiTheme.ACCENT);

        JPanel heroCenter = new JPanel(new BorderLayout(0, 4));
        heroCenter.setOpaque(false);
        heroCenter.add(orbView, BorderLayout.CENTER);
        JPanel heroTexts = new JPanel(new GridLayout(2, 1, 0, 2));
        heroTexts.setOpaque(false);
        heroTexts.add(lblPowerState);
        heroTexts.add(lblValueState);
        heroCenter.add(heroTexts, BorderLayout.SOUTH);

        stateCard.add(lblDeviceHeader, BorderLayout.NORTH);
        stateCard.add(heroCenter, BorderLayout.CENTER);

        // --- Console gói tin ---
        UiTheme.styleLogArea(txtLog);
        JScrollPane scroll = new JScrollPane(txtLog);
        UiTheme.styleScrollPane(scroll);
        RoundedPanel logCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        logCard.setLayout(new BorderLayout(0, 6));
        logCard.setBorder(BorderFactory.createEmptyBorder(10, 14, 12, 14));
        logCard.add(UiTheme.sectionLabel("Nhật ký gói tin (TCP/JSON)"), BorderLayout.NORTH);
        logCard.add(scroll, BorderLayout.CENTER);

        root.add(topStack, BorderLayout.NORTH);
        root.add(stateCard, BorderLayout.CENTER);
        root.add(logCard, BorderLayout.SOUTH);
        setContentPane(root);

        // --- Sự kiện ---
        cboType.addActionListener(e -> updateDefaultName());
        cboRoom.addActionListener(e -> updateDefaultName());
        btnConnect.addActionListener(e -> doConnect());
        btnDisconnect.addActionListener(e -> doDisconnect());
        btnDropNet.addActionListener(e -> doToggleNetworkLoss());
        btnClearLog.addActionListener(e -> txtLog.setText(""));
    }

    private static JLabel mutedLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(UiTheme.TEXT_MUTED);
        l.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD, 12f));
        return l;
    }

    private void updateDefaultName() {
        OptionItem type = (OptionItem) cboType.getSelectedItem();
        OptionItem room = (OptionItem) cboRoom.getSelectedItem();
        if (type != null && room != null) {
            txtName.setText(type.label + " " + room.label.toLowerCase());
            orbView.setState(type.code, false, false, false);
        }
    }

    private void doConnect() {
        OptionItem type = (OptionItem) cboType.getSelectedItem();
        OptionItem room = (OptionItem) cboRoom.getSelectedItem();
        String name = txtName.getText().trim();
        String host = txtHost.getText().trim();
        String secret = txtSecret.getText().trim();

        if (name.isEmpty() || host.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập đầy đủ tên thiết bị và IP Hub.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(txtPort.getText().trim());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Cổng phải là số nguyên hợp lệ.");
            return;
        }

        device = new SimulatedDevice(type.code, room.code, name);
        client = new DeviceClient(device, this);

        setTitle("Thiết bị: " + name + " [" + device.getId() + "]");
        renderDeviceState(device.snapshot());
        setUiConnectionState(false, true);

        client.connect(host, port, secret);
    }

    private void doDisconnect() {
        if (client != null) {
            client.disconnect();
        }
    }

    private void doToggleNetworkLoss() {
        if (client == null || !client.isConnected()) {
            btnDropNet.setSelected(false);
            return;
        }
        boolean dropped = btnDropNet.isSelected();
        client.setNetworkLossSimulated(dropped);
        btnDropNet.setText(dropped ? "Khôi phục mạng" : "Giả lập mất mạng");
        if (dropped) {
            btnDropNet.setBackground(new Color(185, 28, 28));
            stateCard.setFillColor(UiTheme.DANGER_BG);
            stateCard.setBorderColor(UiTheme.DANGER);
            connPill.setStatus("● Giả lập mất mạng", UiTheme.DANGER, UiTheme.DANGER_BG);
            renderDeviceState(device.snapshot());
        } else {
            btnDropNet.setBackground(UiTheme.SURFACE_ALT);
            connPill.setStatus("● Online", UiTheme.SUCCESS, UiTheme.SUCCESS_BG);
            renderDeviceState(device.snapshot());
        }
    }

    private void setConfigEditable(boolean editable) {
        cboType.setEnabled(editable);
        cboRoom.setEnabled(editable);
        txtName.setEditable(editable);
        txtHost.setEditable(editable);
        txtPort.setEditable(editable);
        txtSecret.setEditable(editable);
    }

    private void setUiConnectionState(boolean connected, boolean connecting) {
        boolean busy = connected || connecting;
        setConfigEditable(!busy);
        btnConnect.setEnabled(!busy);
        btnDisconnect.setEnabled(busy);
        btnDropNet.setEnabled(connected);
        if (!connected) {
            btnDropNet.setSelected(false);
            btnDropNet.setText("Giả lập mất mạng");
            btnDropNet.setBackground(UiTheme.SURFACE_ALT);
        }
    }

    private void renderDeviceState(DeviceInfo info) {
        boolean dropped = client != null && client.isNetworkLossSimulated();
        lblDeviceHeader.setText(info.getName() + "  ·  " + info.getId());
        lblPowerState.setText(info.isOn() ? "ĐANG BẬT (ON)" : "ĐANG TẮT (OFF)");

        if (ProtocolConstants.DEVICE_AC.equals(info.getType())) {
            lblValueState.setText("Nhiệt độ cài đặt: " + info.getValue() + " °C");
        } else if (ProtocolConstants.DEVICE_FAN.equals(info.getType())) {
            lblValueState.setText("Tốc độ quạt: mức " + info.getValue());
        } else {
            lblValueState.setText("Loại: Đèn chiếu sáng");
        }

        orbView.setState(info.getType(), info.isOnline(), info.isOn(), dropped);

        if (dropped) {
            stateCard.setFillColor(UiTheme.DANGER_BG);
            stateCard.setBorderColor(UiTheme.DANGER);
            lblPowerState.setForeground(UiTheme.DANGER);
            return;
        }
        if (!info.isOnline()) {
            stateCard.setFillColor(UiTheme.SURFACE);
            stateCard.setBorderColor(UiTheme.BORDER);
            lblPowerState.setForeground(UiTheme.TEXT_MUTED);
        } else if (info.isOn()) {
            stateCard.setFillColor(UiTheme.SURFACE);
            stateCard.setBorderColor(UiTheme.BORDER);
            lblPowerState.setForeground(UiTheme.ACCENT);
        } else {
            stateCard.setFillColor(UiTheme.SURFACE_ALT);
            stateCard.setBorderColor(UiTheme.BORDER);
            lblPowerState.setForeground(UiTheme.TEXT);
        }
    }

    /** Vòng tròn phát sáng mô phỏng trực quan trạng thái thiết bị bằng Graphics2D. */
    private static class DeviceOrbView extends JComponent {
        private String type = ProtocolConstants.DEVICE_LIGHT;
        private boolean online;
        private boolean on;
        private boolean dropped;

        DeviceOrbView() {
            setPreferredSize(new Dimension(110, 96));
        }

        void setState(String type, boolean online, boolean on, boolean dropped) {
            this.type = type;
            this.online = online;
            this.on = on;
            this.dropped = dropped;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;

            Color main = dropped ? UiTheme.DANGER
                    : (!online ? UiTheme.TEXT_MUTED
                    : (on ? UiTheme.ACCENT
                    : UiTheme.BORDER));

            if ((online && on) || dropped) {
                g2.setColor(new Color(main.getRed(), main.getGreen(), main.getBlue(), 40));
                g2.fillOval(cx - 46, cy - 46, 92, 92);
                g2.setColor(new Color(main.getRed(), main.getGreen(), main.getBlue(), 80));
                g2.fillOval(cx - 36, cy - 36, 72, 72);
            }

            g2.setColor(new Color(main.getRed(), main.getGreen(), main.getBlue(), online && on ? 220 : 60));
            g2.fillOval(cx - 28, cy - 28, 56, 56);
            g2.setColor(main);
            g2.setStroke(new BasicStroke(2.2f));
            g2.drawOval(cx - 28, cy - 28, 56, 56);

            String label = ProtocolConstants.DEVICE_LIGHT.equals(type) ? "ĐÈN"
                    : ProtocolConstants.DEVICE_FAN.equals(type) ? "QUẠT" : "AC";
            g2.setFont(new Font(UiTheme.FONT_NAME, Font.BOLD, 13));
            g2.setColor(online && on ? Color.WHITE : UiTheme.TEXT);
            java.awt.FontMetrics fm = g2.getFontMetrics();
            g2.drawString(label, cx - fm.stringWidth(label) / 2, cy - fm.getHeight() / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    private void appendLog(String line) {
        txtLog.append(line + "\n");
        if (txtLog.getDocument().getLength() > MAX_LOG_CHARS) {
            txtLog.replaceRange("", 0, TRIM_LOG_CHARS);
        }
        txtLog.setCaretPosition(txtLog.getDocument().getLength());
    }

    // ===== DeviceClient.DeviceListener =====

    @Override
    public void onLog(String message) {
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] " + message;
        SwingUtilities.invokeLater(() -> appendLog(line));
    }

    @Override
    public void onStateChanged(DeviceInfo snapshot) {
        SwingUtilities.invokeLater(() -> renderDeviceState(snapshot));
    }

    @Override
    public void onConnectionChanged(boolean connected, String statusText) {
        SwingUtilities.invokeLater(() -> {
            boolean connecting = !connected && statusText != null && statusText.contains("Đang kết nối");
            setUiConnectionState(connected, connecting);
            if (connected) {
                connPill.setStatus("● " + statusText, UiTheme.SUCCESS, UiTheme.SUCCESS_BG);
            } else if (connecting) {
                connPill.setStatus("● " + statusText, UiTheme.WARNING, UiTheme.WARNING_BG);
            } else {
                connPill.setStatus("● " + statusText, UiTheme.DANGER, UiTheme.DANGER_BG);
            }
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new DeviceFrame().setVisible(true));
    }
}
