package server.ui;

import common.DeviceInfo;
import common.ProtocolConstants;
import common.UiTheme;
import common.UiTheme.RoundedPanel;
import common.UiTheme.StatusPill;
import common.UiTheme.StyledButton;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import server.logic.AuthService.Role;
import server.logic.AuthService.UserAccount;
import server.logic.CommandParser;
import server.logic.MessageRouter;
import server.network.HubServer;

/**
 * Cửa sổ giám sát Hub Server (giao diện Dashboard Smart Home Hub):
 * - Header thương hiệu, trạng thái hoạt động, nút Khởi động / Dừng Hub.
 * - 4 thẻ KPI: IP Hub, Client đang kết nối, Thiết bị online, Tài khoản hệ thống.
 * - Tab "Thiết bị & Nhật ký": bảng thiết bị và console log thời gian thực.
 * - Tab "Phân quyền người dùng": quản lý vai trò, phòng và loại thiết bị cho từng tài khoản.
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class ServerDashboardFrame extends JFrame {

    private static final int MAX_LOG_CHARS = 300000;
    private static final int TRIM_LOG_CHARS = 100000;

    private final HubServer server;
    private final MessageRouter router;

    // Header & KPI
    private final StatusPill statusPill = new StatusPill("● Đang dừng", UiTheme.DANGER, UiTheme.DANGER_BG);
    private final JLabel lblKpiIp = new JLabel("—");
    private final JLabel lblKpiClients = new JLabel("0");
    private final JLabel lblKpiDevices = new JLabel("0 / 0");
    private final JLabel lblKpiUsers = new JLabel("0");
    private final StyledButton btnStart = UiTheme.successButton("▶ Khởi động Hub");
    private final StyledButton btnStop = UiTheme.dangerButton("■ Dừng Hub");

    // Tab 1: Thiết bị & Nhật ký
    private final DeviceTableModel tableModel = new DeviceTableModel();
    private final JTable table = new JTable(tableModel);
    private final JTextArea txtLog = new JTextArea();

    // Tab 2: Phân quyền người dùng (Admin)
    private final UserTableModel userTableModel = new UserTableModel();
    private final JTable userTable = new JTable(userTableModel);
    private final JLabel lblSelectedUser = new JLabel("(Chọn một tài khoản bên trên)");
    private final JComboBox<Role> cboRole = new JComboBox<>(Role.values());
    private final JLabel lblRoleHint = new JLabel(" ");
    private final JCheckBox chkLiving = new JCheckBox("Phòng khách (living_room)");
    private final JCheckBox chkBedroom = new JCheckBox("Phòng ngủ (bedroom)");
    private final JCheckBox chkKitchen = new JCheckBox("Phòng bếp (kitchen)");
    private final JCheckBox chkBath = new JCheckBox("Phòng tắm (bathroom)");
    private final JCheckBox chkLight = new JCheckBox("Đèn (light)");
    private final JCheckBox chkFan = new JCheckBox("Quạt (fan)");
    private final JCheckBox chkAc = new JCheckBox("Điều hòa (ac)");
    private final StyledButton btnSavePerm = UiTheme.primaryButton("Lưu phân quyền");
    private final StyledButton btnAddUser = UiTheme.successButton("+ Thêm tài khoản");
    private final StyledButton btnDeleteUser = UiTheme.dangerButton("Xóa tài khoản");
    private final StyledButton btnRefreshUsers = UiTheme.ghostButton("Làm mới");
    private String selectedUsername;

    public ServerDashboardFrame(HubServer server) {
        super("Smart Home Hub — Trung tâm Giám sát & Phân quyền (Nhóm 09)");
        UiTheme.applyDefaults();
        this.server = server;
        this.router = server.getRouter();

        buildUi();

        router.addLogListener(line -> SwingUtilities.invokeLater(() -> appendLog(line)));
        router.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));
        router.getAuth().addListener(() -> SwingUtilities.invokeLater(this::refreshUsers));

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                server.stop();
                dispose();
                System.exit(0);
            }
        });
        refresh();
    }

    // ================= Dựng giao diện =================

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(UiTheme.BG);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        // --- Phần trên: Brand Header + KPI Cards ---
        JPanel topWrapper = new JPanel(new BorderLayout(0, 12));
        topWrapper.setOpaque(false);
        topWrapper.add(buildHeaderBar(), BorderLayout.NORTH);
        topWrapper.add(buildKpiRow(), BorderLayout.CENTER);

        // --- Tab workspace ---
        JTabbedPane tabs = new JTabbedPane();
        UiTheme.styleTabbedPane(tabs);
        tabs.addTab("  Thiết bị & Nhật ký  ", buildMonitorPanel());
        tabs.addTab("  Phân quyền người dùng  ", buildPermissionPanel());

        root.add(topWrapper, BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);

        setContentPane(root);
        setPreferredSize(new Dimension(980, 690));
        setMinimumSize(new Dimension(820, 560));
        pack();
        setLocationRelativeTo(null);
        refreshUsers();
    }

    private JPanel buildHeaderBar() {
        RoundedPanel header = new RoundedPanel(14, UiTheme.SURFACE_ALT, UiTheme.BORDER);
        header.setLayout(new BorderLayout(12, 0));
        header.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));

        JPanel brand = new JPanel(new GridLayout(2, 1, 0, 2));
        brand.setOpaque(false);
        JLabel title = new JLabel("Smart Home Hub");
        title.setFont(UiTheme.FONT_TITLE);
        title.setForeground(UiTheme.TEXT);
        JLabel subtitle = new JLabel("Nhóm 09 · Trung tâm điều khiển, đồng bộ & giám sát thiết bị");
        subtitle.setFont(UiTheme.FONT_SMALL.deriveFont(12f));
        subtitle.setForeground(UiTheme.TEXT_MUTED);
        brand.add(title);
        brand.add(subtitle);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(statusPill);
        right.add(btnStart);
        right.add(btnStop);

        btnStart.addActionListener(e -> {
            try {
                server.start();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this,
                        "Không mở được cổng " + server.getPort() + ": " + ex.getMessage(),
                        "Lỗi khởi động Hub", JOptionPane.ERROR_MESSAGE);
            }
            refresh();
        });
        btnStop.addActionListener(e -> {
            server.stop();
            refresh();
        });

        header.add(brand, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildKpiRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 12, 0));
        row.setOpaque(false);
        row.add(UiTheme.createKpiCard("ĐỊA CHỈ IP HUB", lblKpiIp, UiTheme.ACCENT));
        row.add(UiTheme.createKpiCard("CLIENT ĐANG KẾT NỐI", lblKpiClients, UiTheme.TEXT));
        row.add(UiTheme.createKpiCard("THIẾT BỊ ONLINE", lblKpiDevices, UiTheme.SUCCESS));
        row.add(UiTheme.createKpiCard("TÀI KHOẢN HỆ THỐNG", lblKpiUsers, UiTheme.WARNING));
        return row;
    }

    private JPanel buildMonitorPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBackground(UiTheme.BG);
        panel.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));

        // Bảng thiết bị
        UiTheme.styleTable(table);
        table.getColumnModel().getColumn(4).setCellRenderer(new StatusBadgeRenderer(true));
        table.getColumnModel().getColumn(5).setCellRenderer(new StatusBadgeRenderer(false));
        JScrollPane tableScroll = new JScrollPane(table);
        UiTheme.styleScrollPane(tableScroll);

        RoundedPanel tableCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        tableCard.setLayout(new BorderLayout(0, 8));
        tableCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        tableCard.add(UiTheme.sectionLabel("Danh sách thiết bị đã đăng ký"), BorderLayout.NORTH);
        tableCard.add(tableScroll, BorderLayout.CENTER);

        // Nhật ký
        UiTheme.styleLogArea(txtLog);
        JScrollPane logScroll = new JScrollPane(txtLog);
        UiTheme.styleScrollPane(logScroll);

        JPanel logHeader = new JPanel(new BorderLayout());
        logHeader.setOpaque(false);
        logHeader.add(UiTheme.sectionLabel("Nhật ký hoạt động Hub (thời gian thực)"), BorderLayout.WEST);
        StyledButton btnClear = UiTheme.ghostButton("Xóa nhật ký");
        btnClear.addActionListener(e -> txtLog.setText(""));
        logHeader.add(btnClear, BorderLayout.EAST);

        RoundedPanel logCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        logCard.setLayout(new BorderLayout(0, 8));
        logCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        logCard.add(logHeader, BorderLayout.NORTH);
        logCard.add(logScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableCard, logCard);
        UiTheme.styleSplitPane(split);
        split.setResizeWeight(0.42);
        panel.add(split, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildPermissionPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBackground(UiTheme.BG);
        panel.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));

        // Bảng tài khoản
        UiTheme.styleTable(userTable);
        userTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        userTable.getColumnModel().getColumn(1).setCellRenderer(new RoleBadgeRenderer());
        userTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onUserSelected();
            }
        });
        JScrollPane userScroll = new JScrollPane(userTable);
        UiTheme.styleScrollPane(userScroll);

        RoundedPanel listCard = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        listCard.setLayout(new BorderLayout(0, 8));
        listCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        listCard.add(UiTheme.sectionLabel(
                "Danh sách tài khoản (lưu bền vững tại " + router.getAuth().getStoragePath() + ")"),
                BorderLayout.NORTH);
        listCard.add(userScroll, BorderLayout.CENTER);

        // Khung chỉnh quyền cho tài khoản đang chọn
        RoundedPanel editor = new RoundedPanel(12, UiTheme.SURFACE, UiTheme.BORDER);
        editor.setLayout(new BorderLayout(0, 10));
        editor.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel header = new JPanel(new GridBagLayout());
        header.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(2, 4, 2, 10);
        g.anchor = GridBagConstraints.WEST;

        g.gridx = 0; g.gridy = 0;
        JLabel lblUserTitle = new JLabel("Tài khoản đang chọn:");
        lblUserTitle.setForeground(UiTheme.TEXT_MUTED);
        header.add(lblUserTitle, g);

        g.gridx = 1;
        lblSelectedUser.setFont(UiTheme.FONT_SECTION.deriveFont(15f));
        lblSelectedUser.setForeground(UiTheme.ACCENT);
        header.add(lblSelectedUser, g);

        g.gridx = 2;
        JLabel lblRoleTitle = new JLabel("Vai trò:");
        lblRoleTitle.setForeground(UiTheme.TEXT_MUTED);
        header.add(lblRoleTitle, g);

        g.gridx = 3;
        UiTheme.styleComboBox(cboRole);
        header.add(cboRole, g);

        g.gridx = 0; g.gridy = 1; g.gridwidth = 4;
        lblRoleHint.setFont(UiTheme.FONT_SMALL.deriveFont(12f));
        lblRoleHint.setForeground(UiTheme.TEXT_MUTED);
        header.add(lblRoleHint, g);

        for (JCheckBox cb : new JCheckBox[] {chkLiving, chkBedroom, chkKitchen, chkBath, chkLight, chkFan, chkAc}) {
            UiTheme.styleCheckBox(cb);
        }

        RoundedPanel roomsPanel = new RoundedPanel(10, UiTheme.SURFACE_ALT, UiTheme.BORDER);
        roomsPanel.setLayout(new GridLayout(2, 2, 10, 6));
        roomsPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(10, 12, 10, 12),
                BorderFactory.createEmptyBorder(0, 0, 0, 0)));
        UiTheme.addClearBorder(roomsPanel, "Phòng được phép điều khiển");
        roomsPanel.add(chkLiving);
        roomsPanel.add(chkBedroom);
        roomsPanel.add(chkKitchen);
        roomsPanel.add(chkBath);

        RoundedPanel typesPanel = new RoundedPanel(10, UiTheme.SURFACE_ALT, UiTheme.BORDER);
        typesPanel.setLayout(new GridLayout(1, 3, 10, 6));
        UiTheme.addClearBorder(typesPanel, "Loại thiết bị được phép");
        typesPanel.add(chkLight);
        typesPanel.add(chkFan);
        typesPanel.add(chkAc);

        JPanel checksWrapper = new JPanel(new BorderLayout(0, 8));
        checksWrapper.setOpaque(false);
        checksWrapper.add(roomsPanel, BorderLayout.CENTER);
        checksWrapper.add(typesPanel, BorderLayout.SOUTH);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(btnRefreshUsers);
        buttons.add(btnAddUser);
        buttons.add(btnDeleteUser);
        buttons.add(btnSavePerm);

        editor.add(header, BorderLayout.NORTH);
        editor.add(checksWrapper, BorderLayout.CENTER);
        editor.add(buttons, BorderLayout.SOUTH);

        cboRole.addActionListener(e -> updatePermissionControls());
        btnRefreshUsers.addActionListener(e -> refreshUsers());
        btnSavePerm.addActionListener(e -> saveSelectedPermissions());
        btnAddUser.addActionListener(e -> showAddUserDialog());
        btnDeleteUser.addActionListener(e -> deleteSelectedUser());

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, listCard, editor);
        UiTheme.styleSplitPane(split);
        split.setResizeWeight(0.45);
        panel.add(split, BorderLayout.CENTER);
        updatePermissionControls();
        return panel;
    }

    // ================= Phân quyền =================

    private void refreshUsers() {
        List<UserAccount> list = router.getAuth().listUsers();
        userTableModel.setData(list);
        lblKpiUsers.setText(String.valueOf(list.size()));
        if (selectedUsername != null) {
            for (int i = 0; i < list.size(); i++) {
                if (selectedUsername.equals(list.get(i).getUsername())) {
                    userTable.setRowSelectionInterval(i, i);
                    return;
                }
            }
        }
        if (!list.isEmpty()) {
            userTable.setRowSelectionInterval(0, 0);
        } else {
            selectedUsername = null;
            lblSelectedUser.setText("(Chưa có tài khoản)");
            updatePermissionControls();
        }
    }

    private void onUserSelected() {
        int row = userTable.getSelectedRow();
        if (row < 0) {
            return;
        }
        UserAccount acc = userTableModel.getAt(row);
        selectedUsername = acc.getUsername();
        lblSelectedUser.setText(acc.getUsername());
        cboRole.setSelectedItem(acc.getRole());

        Set<String> rooms = acc.getAllowedRooms();
        chkLiving.setSelected(rooms.contains(CommandParser.ROOM_LIVING));
        chkBedroom.setSelected(rooms.contains(CommandParser.ROOM_BEDROOM));
        chkKitchen.setSelected(rooms.contains(CommandParser.ROOM_KITCHEN));
        chkBath.setSelected(rooms.contains(CommandParser.ROOM_BATH));

        Set<String> types = acc.getAllowedDeviceTypes();
        boolean allTypes = (types == null);
        chkLight.setSelected(allTypes || types.contains(ProtocolConstants.DEVICE_LIGHT));
        chkFan.setSelected(allTypes || types.contains(ProtocolConstants.DEVICE_FAN));
        chkAc.setSelected(allTypes || types.contains(ProtocolConstants.DEVICE_AC));

        updatePermissionControls();
    }

    private void updatePermissionControls() {
        boolean hasUser = selectedUsername != null;
        boolean isDefaultAdmin = "admin".equals(selectedUsername);
        Role role = (Role) cboRole.getSelectedItem();

        cboRole.setEnabled(hasUser && !isDefaultAdmin);
        btnSavePerm.setEnabled(hasUser && !isDefaultAdmin);
        btnDeleteUser.setEnabled(hasUser && !isDefaultAdmin);

        boolean enableChecks = hasUser && !isDefaultAdmin && role == Role.USER;
        for (JCheckBox cb : new JCheckBox[] {chkLiving, chkBedroom, chkKitchen, chkBath, chkLight, chkFan, chkAc}) {
            cb.setEnabled(enableChecks);
        }

        if (!hasUser) {
            lblRoleHint.setText("Hãy chọn một tài khoản ở bảng trên.");
        } else if (role == Role.ADMIN) {
            lblRoleHint.setText("ADMIN có toàn quyền mọi phòng, mọi thiết bị và lệnh tất cả/hết toàn nhà.");
        } else if (role == Role.GUEST) {
            lblRoleHint.setText("GUEST chỉ được xem trạng thái (QUERY), không được điều khiển thiết bị.");
        } else {
            lblRoleHint.setText("USER được điều khiển đúng các phòng và loại thiết bị được tick bên dưới.");
        }
    }

    private Set<String> collectSelectedRooms() {
        Set<String> rooms = new HashSet<>();
        if (chkLiving.isSelected()) { rooms.add(CommandParser.ROOM_LIVING); }
        if (chkBedroom.isSelected()) { rooms.add(CommandParser.ROOM_BEDROOM); }
        if (chkKitchen.isSelected()) { rooms.add(CommandParser.ROOM_KITCHEN); }
        if (chkBath.isSelected()) { rooms.add(CommandParser.ROOM_BATH); }
        return rooms;
    }

    private Set<String> collectSelectedTypes() {
        Set<String> types = new HashSet<>();
        if (chkLight.isSelected()) { types.add(ProtocolConstants.DEVICE_LIGHT); }
        if (chkFan.isSelected()) { types.add(ProtocolConstants.DEVICE_FAN); }
        if (chkAc.isSelected()) { types.add(ProtocolConstants.DEVICE_AC); }
        return types;
    }

    private void saveSelectedPermissions() {
        if (selectedUsername == null) {
            return;
        }
        Role role = (Role) cboRole.getSelectedItem();
        Set<String> rooms = role == Role.ADMIN ? allRoomsSet() : collectSelectedRooms();
        Set<String> types = role == Role.ADMIN ? allTypesSet() : collectSelectedTypes();

        if (router.getAuth().updatePermissions(selectedUsername, role, rooms, types)) {
            router.log("Admin cập nhật quyền cho " + selectedUsername + ": role=" + role
                    + ", rooms=" + rooms + ", types=" + types);
            JOptionPane.showMessageDialog(this,
                    "Đã lưu phân quyền cho \"" + selectedUsername + "\" (có hiệu lực ngay).",
                    "Thành công", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void showAddUserDialog() {
        JTextField txtUser = new JTextField(14);
        JPasswordField txtPass = new JPasswordField(14);
        JComboBox<Role> cboNewRole = new JComboBox<>(Role.values());
        cboNewRole.setSelectedItem(Role.USER);

        JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
        form.setBackground(UiTheme.SURFACE);
        JLabel l1 = new JLabel("Tên đăng nhập:");
        JLabel l2 = new JLabel("Mật khẩu (>= 4 ký tự):");
        JLabel l3 = new JLabel("Vai trò:");
        form.add(l1); form.add(txtUser);
        form.add(l2); form.add(txtPass);
        form.add(l3); form.add(cboNewRole);

        int res = JOptionPane.showConfirmDialog(this, form, "Thêm tài khoản mới",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (res != JOptionPane.OK_OPTION) {
            return;
        }
        String u = txtUser.getText().trim();
        String p = new String(txtPass.getPassword());
        Role r = (Role) cboNewRole.getSelectedItem();
        Set<String> rooms = r == Role.GUEST ? new HashSet<>() : allRoomsSet();
        Set<String> types = r == Role.GUEST ? new HashSet<>() : allTypesSet();

        if (router.getAuth().registerUser(u, p, r, rooms, types)) {
            selectedUsername = u;
            router.log("Admin tạo tài khoản mới: " + u + " (role=" + r + ")");
            refreshUsers();
        } else {
            JOptionPane.showMessageDialog(this,
                    "Không tạo được tài khoản (tên trùng, có khoảng trắng hoặc mật khẩu < 4 ký tự).",
                    "Lỗi", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void deleteSelectedUser() {
        if (selectedUsername == null || "admin".equals(selectedUsername)) {
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc muốn xóa tài khoản \"" + selectedUsername + "\"?",
                "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        String deleted = selectedUsername;
        if (router.getAuth().deleteUser(deleted)) {
            router.log("Admin xóa tài khoản: " + deleted);
            selectedUsername = null;
            refreshUsers();
        }
    }

    private static Set<String> allRoomsSet() {
        return new HashSet<>(Arrays.asList(
                CommandParser.ROOM_LIVING,
                CommandParser.ROOM_BEDROOM,
                CommandParser.ROOM_KITCHEN,
                CommandParser.ROOM_BATH));
    }

    private static Set<String> allTypesSet() {
        return new HashSet<>(Arrays.asList(
                ProtocolConstants.DEVICE_LIGHT,
                ProtocolConstants.DEVICE_FAN,
                ProtocolConstants.DEVICE_AC));
    }

    // ================= Cập nhật =================

    /** Cập nhật bảng, thẻ KPI, trạng thái và nút bấm. Gọi trên luồng giao diện. */
    public void refresh() {
        tableModel.setData(router.getRegistry().snapshot());

        if (server.isRunning()) {
            statusPill.setStatus("● Đang chạy · Cổng " + server.getPort(), UiTheme.SUCCESS, UiTheme.SUCCESS_BG);
        } else {
            statusPill.setStatus("● Đang dừng", UiTheme.DANGER, UiTheme.DANGER_BG);
        }
        lblKpiIp.setText(localIp());
        lblKpiClients.setText(String.valueOf(router.getClientCount()));
        lblKpiDevices.setText(router.getRegistry().onlineCount() + " / " + router.getRegistry().size());
        lblKpiUsers.setText(String.valueOf(router.getAuth().listUsers().size()));

        btnStart.setEnabled(!server.isRunning());
        btnStop.setEnabled(server.isRunning());
    }

    private void appendLog(String line) {
        txtLog.append(line + "\n");
        if (txtLog.getDocument().getLength() > MAX_LOG_CHARS) {
            txtLog.replaceRange("", 0, TRIM_LOG_CHARS);
        }
        txtLog.setCaretPosition(txtLog.getDocument().getLength());
    }

    private static String localIp() {
        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (IOException ex) {
            return "?";
        }
    }

    // ================= Bảng thiết bị =================

    private static class DeviceTableModel extends AbstractTableModel {

        private final String[] columns = {"ID", "Tên thiết bị", "Phòng", "Loại", "Kết nối", "Trạng thái", "Giá trị"};
        private List<DeviceInfo> data = new ArrayList<>();

        void setData(List<DeviceInfo> newData) {
            this.data = newData;
            fireTableDataChanged();
        }

        @Override public int getRowCount() { return data.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int c) { return columns[c]; }

        @Override
        public Object getValueAt(int row, int col) {
            DeviceInfo d = data.get(row);
            switch (col) {
                case 0: return d.getId();
                case 1: return d.getName();
                case 2: return d.getRoom();
                case 3: return d.getType();
                case 4: return d.isOnline() ? "Online" : "Offline";
                case 5: return d.isOn() ? "BẬT" : "TẮT";
                default:
                    if (ProtocolConstants.DEVICE_AC.equals(d.getType())) {
                        return d.isOn() ? d.getValue() + " °C" : "-";
                    }
                    if (ProtocolConstants.DEVICE_FAN.equals(d.getType())) {
                        return d.isOn() ? "Mức " + d.getValue() : "-";
                    }
                    return "-";
            }
        }
    }

    /** Tô màu cột Kết nối (Online/Offline) và Trạng thái (BẬT/TẮT) trên nền tối. */
    private static class StatusBadgeRenderer extends DefaultTableCellRenderer {
        private final boolean isConnectionCol;

        StatusBadgeRenderer(boolean isConnectionCol) {
            this.isConnectionCol = isConnectionCol;
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                boolean focus, int row, int col) {
            JLabel c = (JLabel) super.getTableCellRendererComponent(t, value, selected, focus, row, col);
            c.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            c.setFont(UiTheme.FONT_BOLD.deriveFont(12f));
            if (selected) {
                c.setBackground(new Color(48, 54, 103));
                c.setForeground(Color.WHITE);
                return c;
            }
            c.setBackground(row % 2 == 0 ? UiTheme.SURFACE : UiTheme.SURFACE_ALT);
            if (isConnectionCol) {
                c.setForeground("Online".equals(value) ? UiTheme.SUCCESS : UiTheme.DANGER);
            } else {
                c.setForeground("BẬT".equals(value) ? UiTheme.ACCENT : UiTheme.TEXT_MUTED);
            }
            return c;
        }
    }

    private static class RoleBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                boolean focus, int row, int col) {
            JLabel c = (JLabel) super.getTableCellRendererComponent(t, value, selected, focus, row, col);
            c.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            c.setFont(UiTheme.FONT_BOLD.deriveFont(12f));
            if (selected) {
                c.setBackground(new Color(48, 54, 103));
                c.setForeground(Color.WHITE);
                return c;
            }
            c.setBackground(row % 2 == 0 ? UiTheme.SURFACE : UiTheme.SURFACE_ALT);
            String s = String.valueOf(value);
            if ("ADMIN".equals(s)) {
                c.setForeground(UiTheme.WARNING);
            } else if ("USER".equals(s)) {
                c.setForeground(UiTheme.ACCENT);
            } else {
                c.setForeground(UiTheme.TEXT_MUTED);
            }
            return c;
        }
    }

    // ================= Bảng tài khoản / phân quyền =================

    private static class UserTableModel extends AbstractTableModel {

        private final String[] columns = {"Tài khoản", "Vai trò", "Phòng được phép", "Thiết bị được phép"};
        private List<UserAccount> data = new ArrayList<>();

        void setData(List<UserAccount> newData) {
            this.data = newData;
            fireTableDataChanged();
        }

        UserAccount getAt(int row) {
            return data.get(row);
        }

        @Override public int getRowCount() { return data.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int c) { return columns[c]; }

        @Override
        public Object getValueAt(int row, int col) {
            UserAccount u = data.get(row);
            switch (col) {
                case 0: return u.getUsername();
                case 1: return u.getRole();
                case 2: return formatRooms(u);
                default: return formatTypes(u);
            }
        }

        private static String formatRooms(UserAccount u) {
            if (u.getRole() == Role.ADMIN) { return "Tất cả"; }
            if (u.getRole() == Role.GUEST) { return "(Chỉ xem)"; }
            Set<String> r = u.getAllowedRooms();
            if (r.isEmpty()) { return "(Không có)"; }
            List<String> names = new ArrayList<>();
            if (r.contains(CommandParser.ROOM_LIVING)) { names.add("Phòng khách"); }
            if (r.contains(CommandParser.ROOM_BEDROOM)) { names.add("Phòng ngủ"); }
            if (r.contains(CommandParser.ROOM_KITCHEN)) { names.add("Phòng bếp"); }
            if (r.contains(CommandParser.ROOM_BATH)) { names.add("Phòng tắm"); }
            return String.join(", ", names);
        }

        private static String formatTypes(UserAccount u) {
            if (u.getRole() == Role.ADMIN) { return "Tất cả"; }
            if (u.getRole() == Role.GUEST) { return "(Chỉ xem)"; }
            Set<String> t = u.getAllowedDeviceTypes();
            if (t == null) { return "Tất cả"; }
            if (t.isEmpty()) { return "(Không có)"; }
            List<String> names = new ArrayList<>();
            if (t.contains(ProtocolConstants.DEVICE_LIGHT)) { names.add("Đèn"); }
            if (t.contains(ProtocolConstants.DEVICE_FAN)) { names.add("Quạt"); }
            if (t.contains(ProtocolConstants.DEVICE_AC)) { names.add("Điều hòa"); }
            return String.join(", ", names);
        }
    }
}
