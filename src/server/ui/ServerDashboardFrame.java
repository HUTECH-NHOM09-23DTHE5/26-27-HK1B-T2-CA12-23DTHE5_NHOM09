package server.ui;

import common.DeviceInfo;
import common.ProtocolConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import server.logic.MessageRouter;
import server.network.HubServer;

/**
 * Cua so giam sat Hub: trang thai Hub (cong, dia chi IP de Client/Thiet bi ket noi tu may khac),
 * bang thiet bi (online/offline, bat/tat, gia tri) cap nhat tuc thi, va nhat ky hoat dong.
 * Co nut Khoi dong / Dung Hub.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class ServerDashboardFrame extends JFrame {

    private static final int MAX_LOG_CHARS = 300000;
    private static final int TRIM_LOG_CHARS = 100000;

    private final HubServer server;
    private final MessageRouter router;

    private final JLabel lblStatus = new JLabel();
    private final JLabel lblSummary = new JLabel();
    private final JButton btnStart = new JButton("Khoi dong Hub");
    private final JButton btnStop = new JButton("Dung Hub");
    private final DeviceTableModel tableModel = new DeviceTableModel();
    private final JTable table = new JTable(tableModel);
    private final JTextArea txtLog = new JTextArea();

    public ServerDashboardFrame(HubServer server) {
        super("Smart Home Hub - Giam sat (Nhom 09)");
        this.server = server;
        this.router = server.getRouter();

        buildUi();

        router.addLogListener(line -> SwingUtilities.invokeLater(() -> appendLog(line)));
        router.addChangeListener(() -> SwingUtilities.invokeLater(this::refresh));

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

    // ================= Dung giao dien =================

    private void buildUi() {
        // --- Phan tren: trang thai + nut ---
        JPanel top = new JPanel(new BorderLayout());
        top.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        JPanel info = new JPanel(new BorderLayout());
        lblStatus.setFont(lblStatus.getFont().deriveFont(Font.BOLD, 14f));
        info.add(lblStatus, BorderLayout.NORTH);
        info.add(lblSummary, BorderLayout.SOUTH);
        top.add(info, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(btnStart);
        buttons.add(btnStop);
        top.add(buttons, BorderLayout.EAST);

        btnStart.addActionListener(e -> {
            try {
                server.start();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this,
                        "Khong mo duoc cong " + server.getPort() + ": " + ex.getMessage(),
                        "Loi khoi dong Hub", JOptionPane.ERROR_MESSAGE);
            }
            refresh();
        });
        btnStop.addActionListener(e -> {
            server.stop();
            refresh();
        });

        // --- Bang thiet bi ---
        table.setRowHeight(22);
        table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(4).setCellRenderer(new OnlineRenderer());
        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createTitledBorder("Thiet bi"));

        // --- Nhat ky ---
        txtLog.setEditable(false);
        txtLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        txtLog.setLineWrap(true);
        txtLog.setWrapStyleWord(true);
        JScrollPane logScroll = new JScrollPane(txtLog);

        JButton btnClear = new JButton("Xoa nhat ky");
        btnClear.addActionListener(e -> txtLog.setText(""));
        JPanel logTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        logTools.add(btnClear);

        JPanel logPanel = new JPanel(new BorderLayout());
        logPanel.setBorder(BorderFactory.createTitledBorder("Nhat ky"));
        logPanel.add(logScroll, BorderLayout.CENTER);
        logPanel.add(logTools, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, logPanel);
        split.setResizeWeight(0.4);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(top, BorderLayout.NORTH);
        getContentPane().add(split, BorderLayout.CENTER);

        setPreferredSize(new Dimension(900, 620));
        pack();
        setLocationRelativeTo(null);
    }

    // ================= Cap nhat =================

    /** Cap nhat bang, trang thai va nut bam. Goi tren luong giao dien. */
    public void refresh() {
        tableModel.setData(router.getRegistry().snapshot());

        if (server.isRunning()) {
            lblStatus.setText("Hub dang chay - cong " + server.getPort());
            lblStatus.setForeground(new Color(0, 130, 60));
        } else {
            lblStatus.setText("Hub dang dung");
            lblStatus.setForeground(Color.RED.darker());
        }
        lblSummary.setText("Dia chi IP may nay: " + localIp()
                + "   |   Client: " + router.getClientCount()
                + "   |   Thiet bi online: " + router.getRegistry().onlineCount()
                + "/" + router.getRegistry().size());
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

    // ================= Bang thiet bi =================

    private static class DeviceTableModel extends AbstractTableModel {

        private final String[] columns = {"ID", "Ten", "Phong", "Loai", "Ket noi", "Trang thai", "Gia tri"};
        private List<DeviceInfo> data = new ArrayList<>();

        void setData(List<DeviceInfo> newData) {
            this.data = newData;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return data.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int c) {
            return columns[c];
        }

        @Override
        public Object getValueAt(int row, int col) {
            DeviceInfo d = data.get(row);
            switch (col) {
                case 0: return d.getId();
                case 1: return d.getName();
                case 2: return d.getRoom();
                case 3: return d.getType();
                case 4: return d.isOnline() ? "Online" : "Offline";
                case 5: return d.isOn() ? "BAT" : "TAT";
                default:
                    if (ProtocolConstants.DEVICE_AC.equals(d.getType())) {
                        return d.isOn() ? d.getValue() + " do C" : "-";
                    }
                    if (ProtocolConstants.DEVICE_FAN.equals(d.getType())) {
                        return d.isOn() ? "toc do " + d.getValue() : "-";
                    }
                    return "-";
            }
        }
    }

    /** To mau cot Ket noi: xanh khi online, do khi offline. */
    private static class OnlineRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                boolean focus, int row, int col) {
            Component c = super.getTableCellRendererComponent(t, value, selected, focus, row, col);
            if (!selected) {
                c.setForeground("Online".equals(value) ? new Color(0, 130, 60) : Color.RED.darker());
            }
            return c;
        }
    }
}
