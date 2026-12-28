package device.ui;

import common.Config;
import common.DeviceInfo;
import common.ProtocolConstants;
import device.model.SimulatedDevice;
import device.network.DeviceClient;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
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
 * Cua so gia lap thiet bi (den / quat / dieu hoa) ket noi toi Hub Server.
 * Co the chay nhieu lan bang Run File (Shift+F6) de mo phong nhieu thiet bi cung luc.
 *
 * @author Ho ten: Dinh Nguyen Hoang Trang Nha
 *         MSSV: [dien MSSV]
 *         Lop: 23DTHE5
 */
public class DeviceFrame extends JFrame implements DeviceClient.DeviceListener {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** Gioi han ky tu log, dong bo voi ServerDashboardFrame. */
    private static final int MAX_LOG_CHARS = 300000;
    private static final int TRIM_LOG_CHARS = 100000;

    /** Bang mau trang thai, dong bo voi ServerDashboardFrame. */
    private static final Color COLOR_ONLINE     = new Color(0, 130, 60);
    private static final Color COLOR_OFFLINE    = Color.RED.darker();
    private static final Color COLOR_CONNECTING = new Color(180, 110, 0);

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

    private final JButton btnConnect = new JButton("Kết nối");
    private final JButton btnDisconnect = new JButton("Ngắt kết nối");
    private final JToggleButton btnDropNet = new JToggleButton("Giả lập mất mạng");
    private final JButton btnClearLog = new JButton("Xóa nhật ký");

    private final JPanel stateCard = new JPanel(new BorderLayout(8, 8));
    private final JLabel lblDeviceHeader = new JLabel("Chưa kết nối", SwingConstants.CENTER);
    private final JLabel lblPowerState = new JLabel("OFF", SwingConstants.CENTER);
    private final JLabel lblValueState = new JLabel(" ", SwingConstants.CENTER);
    private final JLabel lblConnStatus = new JLabel("Trạng thái mạng: Offline", SwingConstants.CENTER);

    private final JTextArea txtLog = new JTextArea(10, 48);

    private SimulatedDevice device;
    private DeviceClient client;

    public DeviceFrame() {
        super("Smart Home - Thiết bị giả lập (Nhóm 09)");
        initUi();
        updateDefaultName();
        setUiConnectionState(false, false);
        lblConnStatus.setForeground(COLOR_OFFLINE);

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
        setMinimumSize(new Dimension(560, 520));
        setLocationByPlatform(true);
    }

    private void initUi() {
        setLayout(new BorderLayout(10, 10));

        // ===== 1. Panel cau hinh =====
        JPanel configPanel = new JPanel(new GridBagLayout());
        configPanel.setBorder(BorderFactory.createTitledBorder("Cấu hình thiết bị & kết nối"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 6, 4, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        configPanel.add(new JLabel("Loại thiết bị:"), g);
        g.gridx = 1; g.weightx = 0.5;
        configPanel.add(cboType, g);
        g.gridx = 2; g.weightx = 0;
        configPanel.add(new JLabel("Phòng:"), g);
        g.gridx = 3; g.weightx = 0.5;
        configPanel.add(cboRoom, g);

        g.gridx = 0; g.gridy = 1; g.weightx = 0;
        configPanel.add(new JLabel("Tên hiển thị:"), g);
        g.gridx = 1; g.gridwidth = 3; g.weightx = 1.0;
        configPanel.add(txtName, g);
        g.gridwidth = 1;

        g.gridx = 0; g.gridy = 2; g.weightx = 0;
        configPanel.add(new JLabel("IP Hub:"), g);
        g.gridx = 1; g.weightx = 0.5;
        configPanel.add(txtHost, g);
        g.gridx = 2; g.weightx = 0;
        configPanel.add(new JLabel("Cổng:"), g);
        g.gridx = 3; g.weightx = 0.5;
        configPanel.add(txtPort, g);

        g.gridx = 0; g.gridy = 3; g.weightx = 0;
        configPanel.add(new JLabel("Mã bí mật:"), g);
        g.gridx = 1; g.gridwidth = 3; g.weightx = 1.0;
        configPanel.add(txtSecret, g);
        g.gridwidth = 1;

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 4));
        btnRow.add(btnConnect);
        btnRow.add(btnDisconnect);
        btnRow.add(btnDropNet);
        btnRow.add(btnClearLog);

        JPanel topPanel = new JPanel(new BorderLayout(4, 4));
        topPanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));
        topPanel.add(configPanel, BorderLayout.CENTER);
        topPanel.add(btnRow, BorderLayout.SOUTH);
        add(topPanel, BorderLayout.NORTH);

        // ===== 2. Panel hien thi trang thai thiet bi =====
        stateCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(4, 10, 4, 10),
                BorderFactory.createLineBorder(Color.GRAY, 2)));
        stateCard.setOpaque(true);
        stateCard.setBackground(new Color(235, 238, 242));

        lblDeviceHeader.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        lblPowerState.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 32));
        lblValueState.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        lblConnStatus.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));

        JPanel centerInfo = new JPanel(new BorderLayout(4, 4));
        centerInfo.setOpaque(false);
        centerInfo.add(lblPowerState, BorderLayout.CENTER);
        centerInfo.add(lblValueState, BorderLayout.SOUTH);

        stateCard.add(lblDeviceHeader, BorderLayout.NORTH);
        stateCard.add(centerInfo, BorderLayout.CENTER);
        stateCard.add(lblConnStatus, BorderLayout.SOUTH);

        JPanel centerWrapper = new JPanel(new BorderLayout());
        centerWrapper.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        centerWrapper.add(stateCard, BorderLayout.CENTER);
        add(centerWrapper, BorderLayout.CENTER);

        // ===== 3. Panel log =====
        txtLog.setEditable(false);
        txtLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        txtLog.setLineWrap(true);
        txtLog.setWrapStyleWord(true);
        JScrollPane scroll = new JScrollPane(txtLog);
        scroll.setBorder(BorderFactory.createTitledBorder("Nhật ký gói tin"));
        JPanel bottomWrapper = new JPanel(new BorderLayout());
        bottomWrapper.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
        bottomWrapper.add(scroll, BorderLayout.CENTER);
        add(bottomWrapper, BorderLayout.SOUTH);

        // ===== Su kien =====
        cboType.addActionListener(e -> updateDefaultName());
        cboRoom.addActionListener(e -> updateDefaultName());
        btnConnect.addActionListener(e -> doConnect());
        btnDisconnect.addActionListener(e -> doDisconnect());
        btnDropNet.addActionListener(e -> doToggleNetworkLoss());
        btnClearLog.addActionListener(e -> txtLog.setText(""));
    }

    private void updateDefaultName() {
        OptionItem type = (OptionItem) cboType.getSelectedItem();
        OptionItem room = (OptionItem) cboRoom.getSelectedItem();
        if (type != null && room != null) {
            txtName.setText(type.label + " " + room.label.toLowerCase());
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
            stateCard.setBackground(new Color(255, 224, 224));
            lblConnStatus.setText("Trạng thái mạng: ĐANG GIẢ LẬP MẤT MẠNG");
            lblConnStatus.setForeground(COLOR_OFFLINE);
        } else {
            renderDeviceState(device.snapshot());
            lblConnStatus.setText("Trạng thái mạng: Online");
            lblConnStatus.setForeground(COLOR_ONLINE);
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
        }
    }

    private void renderDeviceState(DeviceInfo info) {
        lblDeviceHeader.setText(info.getName() + "  [" + info.getId() + "]");
        lblPowerState.setText(info.isOn() ? "ĐANG BẬT (ON)" : "ĐANG TẮT (OFF)");

        if (ProtocolConstants.DEVICE_AC.equals(info.getType())) {
            lblValueState.setText("Nhiệt độ: " + info.getValue() + " °C");
        } else if (ProtocolConstants.DEVICE_FAN.equals(info.getType())) {
            lblValueState.setText("Tốc độ quạt: mức " + info.getValue());
        } else {
            lblValueState.setText("Loại: Đèn chiếu sáng");
        }

        if (client != null && client.isNetworkLossSimulated()) {
            stateCard.setBackground(new Color(255, 224, 224));
            lblPowerState.setForeground(COLOR_OFFLINE);
            return;
        }

        if (!info.isOnline()) {
            stateCard.setBackground(new Color(235, 238, 242));
            lblPowerState.setForeground(Color.DARK_GRAY);
        } else if (info.isOn()) {
            stateCard.setBackground(new Color(220, 247, 225));
            lblPowerState.setForeground(COLOR_ONLINE);
        } else {
            stateCard.setBackground(new Color(245, 245, 245));
            lblPowerState.setForeground(new Color(90, 90, 90));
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
            boolean connecting = !connected && statusText != null && statusText.contains("Dang ket noi");
            setUiConnectionState(connected, connecting);
            lblConnStatus.setText("Trạng thái mạng: " + statusText);
            if (connected) {
                lblConnStatus.setForeground(COLOR_ONLINE);
            } else if (connecting) {
                lblConnStatus.setForeground(COLOR_CONNECTING);
            } else {
                lblConnStatus.setForeground(COLOR_OFFLINE);
            }
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new DeviceFrame().setVisible(true));
    }
}