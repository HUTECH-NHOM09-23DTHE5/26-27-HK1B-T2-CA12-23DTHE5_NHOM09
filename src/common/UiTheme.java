package common;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;

/**
 * Bộ giao diện Linear cho Smart Home Hub: nền near-black, surface phân tầng,
 * viền hairline và điểm nhấn lavender-blue.
 * Không dùng thư viện ngoài, chỉ dùng Java Swing và Graphics2D thuần.
 *
 * @author Họ tên: Võ Ngọc Đức Mạnh
 *         MSSV: 2380601321
 *         Lớp: 23DTHE5
 */
public final class UiTheme {

    private UiTheme() {
    }

    // ===== Linear design tokens =====
    public static final Color BG          = new Color(1, 1, 2);       // #010102 canvas
    public static final Color SURFACE     = new Color(15, 16, 17);    // #0F1011 surface 1
    public static final Color SURFACE_ALT = new Color(20, 21, 22);    // #141516 surface 2
    public static final Color INPUT_BG    = new Color(24, 25, 26);    // #18191A surface 3
    public static final Color BORDER      = new Color(35, 37, 42);    // #23252A hairline

    public static final Color TEXT        = new Color(247, 248, 248); // #F7F8F8 ink
    public static final Color TEXT_MUTED  = new Color(208, 214, 224); // #D0D6E0 muted ink
    public static final Color TEXT_SUBTLE = new Color(138, 143, 152); // #8A8F98 subtle ink

    public static final Color ACCENT      = new Color(94, 106, 210);  // #5E6AD2 Linear lavender-blue
    public static final Color ACCENT_DARK = new Color(94, 106, 210);
    public static final Color ACCENT_HOVER = new Color(130, 143, 255); // #828FFF
    public static final Color SUCCESS     = new Color(34, 197, 94);   // #22C55E xanh lá ON/Online
    public static final Color SUCCESS_BG  = new Color(19, 44, 34);    // nền thẻ khi BẬT
    public static final Color DANGER      = new Color(239, 68, 68);   // #EF4444 đỏ Offline/Lỗi
    public static final Color DANGER_BG   = new Color(46, 22, 27);    // nền thẻ khi mất mạng
    public static final Color WARNING     = new Color(245, 158, 11);  // #F59E0B vàng cam đang kết nối
    public static final Color WARNING_BG  = new Color(48, 36, 17);

    // ===== Phông chữ =====
    public static final String FONT_NAME = pickFontName();
    public static final Font FONT_TITLE   = new Font(FONT_NAME, Font.BOLD, 18);
    public static final Font FONT_SECTION = new Font(FONT_NAME, Font.BOLD, 13);
    public static final Font FONT_BODY    = new Font(FONT_NAME, Font.PLAIN, 13);
    public static final Font FONT_BOLD    = new Font(FONT_NAME, Font.BOLD, 13);
    public static final Font FONT_SMALL   = new Font(FONT_NAME, Font.PLAIN, 11);
    public static final Font FONT_KPI     = new Font(FONT_NAME, Font.BOLD, 20);
    public static final Font FONT_MONO    = new Font("Consolas", Font.PLAIN, 12);

    private static String pickFontName() {
        String os = System.getProperty("os.name", "");
        return os.startsWith("Windows") ? "Segoe UI" : Font.SANS_SERIF;
    }

    /** Áp dụng mặc định tối cho hộp thoại/popup và các thành phần chuẩn. */
    public static void applyDefaults() {
        UIManager.put("Panel.background", BG);
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Label.font", FONT_BODY);
        UIManager.put("Button.font", FONT_BOLD);
        UIManager.put("TextField.font", FONT_BODY);
        UIManager.put("PasswordField.font", FONT_BODY);
        UIManager.put("ComboBox.font", FONT_BODY);
        UIManager.put("CheckBox.font", FONT_BODY);
        UIManager.put("Table.font", FONT_BODY);
        UIManager.put("TableHeader.font", FONT_BOLD);
        UIManager.put("ToolTip.background", SURFACE);
        UIManager.put("ToolTip.foreground", TEXT);
    }

    public static Border cardPadding(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    // ===== Thẻ bo góc (RoundedPanel) =====
    public static class RoundedPanel extends JPanel {
        private int radius;
        private Color fillColor;
        private Color borderColor;
        private float borderWidth = 1f;

        public RoundedPanel(int radius, Color fillColor, Color borderColor) {
            this.radius = radius;
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            setOpaque(false);
        }

        public void setFillColor(Color c) {
            this.fillColor = c;
            repaint();
        }

        public void setBorderColor(Color c) {
            this.borderColor = c;
            repaint();
        }

        public void setBorderWidth(float w) {
            this.borderWidth = w;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float inset = borderWidth / 2f + 0.5f;
            RoundRectangle2D rr = new RoundRectangle2D.Float(
                    inset, inset, getWidth() - inset * 2, getHeight() - inset * 2, radius, radius);
            if (fillColor != null) {
                g2.setColor(fillColor);
                g2.fill(rr);
            }
            if (borderColor != null && borderWidth > 0) {
                g2.setColor(borderColor);
                g2.setStroke(new BasicStroke(borderWidth));
                g2.draw(rr);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ===== Huy hiệu trạng thái dạng viên thuốc (StatusPill) =====
    public static class StatusPill extends JLabel {
        private Color pillBg;
        private Color dotColor;

        public StatusPill(String text, Color dotColor, Color pillBg) {
            super(text);
            this.dotColor = dotColor;
            this.pillBg = pillBg;
            setFont(FONT_SMALL.deriveFont(Font.BOLD, 12f));
            setForeground(dotColor);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        }

        public void setStatus(String text, Color dotColor, Color pillBg) {
            setText(text);
            this.dotColor = dotColor;
            this.pillBg = pillBg;
            setForeground(dotColor);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int h = getHeight();
            int w = getWidth();
            g2.setColor(pillBg);
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(new Color(dotColor.getRed(), dotColor.getGreen(), dotColor.getBlue(), 110));
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ===== Nút bo góc phẳng (StyledButton) =====
    public static class StyledButton extends JButton {
        private Color baseBg;
        private Color hoverBg;
        private Color fg;
        private boolean hovered;

        public StyledButton(String text, Color baseBg, Color fg) {
            super(text);
            this.baseBg = baseBg;
            this.hoverBg = brighten(baseBg, 18);
            this.fg = fg;
            setFont(FONT_BOLD.deriveFont(12.5f));
            setForeground(fg);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
            });
        }

        public void setColors(Color baseBg, Color fg) {
            this.baseBg = baseBg;
            this.hoverBg = brighten(baseBg, 18);
            this.fg = fg;
            setForeground(fg);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill;
            if (!isEnabled()) {
                fill = new Color(36, 48, 66);
            } else if (getModel().isPressed()) {
                fill = darken(baseBg, 18);
            } else if (hovered) {
                fill = hoverBg;
            } else {
                fill = baseBg;
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);

            FontMetrics fm = g2.getFontMetrics(getFont());
            String t = getText();
            int tx = (getWidth() - fm.stringWidth(t)) / 2;
            int ty = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g2.setFont(getFont());
            g2.setColor(isEnabled() ? fg : TEXT_MUTED);
            g2.drawString(t, tx, ty);
            g2.dispose();
        }
    }

    public static StyledButton primaryButton(String text) {
        return new StyledButton(text, ACCENT_DARK, Color.WHITE);
    }

    public static StyledButton successButton(String text) {
        return new StyledButton(text, new Color(22, 163, 74), Color.WHITE);
    }

    public static StyledButton dangerButton(String text) {
        return new StyledButton(text, new Color(185, 28, 28), Color.WHITE);
    }

    public static StyledButton ghostButton(String text) {
        return new StyledButton(text, SURFACE, TEXT);
    }

    public static void styleToggleButton(JToggleButton btn) {
        btn.setFont(FONT_BOLD.deriveFont(12.5f));
        btn.setForeground(TEXT);
        btn.setBackground(SURFACE_ALT);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)));
    }

    // ===== Các hàm định dạng thành phần chuẩn =====
    public static void styleTextField(JTextField tf) {
        tf.setBackground(INPUT_BG);
        tf.setForeground(TEXT);
        tf.setCaretColor(ACCENT);
        tf.setFont(FONT_BODY);
        tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
    }

    public static void stylePasswordField(JPasswordField pf) {
        styleTextField(pf);
    }

    public static void styleComboBox(JComboBox<?> cb) {
        cb.setBackground(INPUT_BG);
        cb.setForeground(TEXT);
        cb.setFont(FONT_BODY);
        cb.setBorder(BorderFactory.createLineBorder(BORDER, 1));
    }

    public static void styleCheckBox(JCheckBox cb) {
        cb.setOpaque(false);
        cb.setForeground(TEXT);
        cb.setFont(FONT_BODY);
        cb.setFocusPainted(false);
        cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public static void styleLogArea(JTextArea area) {
        area.setEditable(false);
        area.setBackground(INPUT_BG);
        area.setForeground(new Color(203, 213, 225));
        area.setCaretColor(ACCENT);
        area.setFont(FONT_MONO);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
    }

    public static void styleScrollPane(JScrollPane sp) {
        sp.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        sp.getViewport().setBackground(INPUT_BG);
        sp.setBackground(SURFACE);
        sp.getVerticalScrollBar().setUnitIncrement(16);
    }

    public static void styleSplitPane(JSplitPane split) {
        split.setBorder(null);
        split.setBackground(BG);
        split.setDividerSize(6);
    }

    public static void styleTable(JTable table) {
        table.setBackground(SURFACE);
        table.setForeground(TEXT);
        table.setSelectionBackground(new Color(48, 54, 103));
        table.setSelectionForeground(Color.WHITE);
        table.setGridColor(BORDER);
        table.setRowHeight(28);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setFont(FONT_BODY);

        JTableHeader header = table.getTableHeader();
        header.setBackground(SURFACE_ALT);
        header.setForeground(TEXT_MUTED);
        header.setFont(FONT_SMALL.deriveFont(Font.BOLD, 12f));
        header.setPreferredSize(new Dimension(0, 32));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        header.setReorderingAllowed(false);

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value,
                    boolean selected, boolean focused, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, value, selected, focused, row, col);
                if (c instanceof JLabel) {
                    ((JLabel) c).setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                }
                if (selected) {
                    c.setBackground(new Color(48, 54, 103));
                    c.setForeground(Color.WHITE);
                } else {
                    c.setBackground(row % 2 == 0 ? SURFACE : SURFACE_ALT);
                    c.setForeground(TEXT);
                }
                return c;
            }
        });
    }

    public static void styleTabbedPane(JTabbedPane tabs) {
        tabs.setFont(FONT_BOLD);
        tabs.setBackground(BG);
        tabs.setForeground(TEXT_MUTED);
        tabs.setOpaque(true);
        tabs.setUI(new BasicTabbedPaneUI() {
            @Override
            protected void installDefaults() {
                super.installDefaults();
                contentBorderInsets = new Insets(1, 0, 0, 0);
                tabAreaInsets = new Insets(0, 6, 0, 6);
                tabInsets = new Insets(8, 18, 8, 18);
                selectedTabPadInsets = new Insets(0, 0, 0, 0);
            }

            @Override
            protected void paintTabBackground(Graphics g, int placement, int index,
                    int x, int y, int w, int h, boolean isSelected) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(isSelected ? SURFACE : BG);
                g2.fillRect(x, y, w, h);
                if (isSelected) {
                    g2.setColor(ACCENT);
                    g2.fillRect(x, y + h - 3, w, 3);
                }
                g2.dispose();
            }

            @Override
            protected void paintTabBorder(Graphics g, int placement, int index,
                    int x, int y, int w, int h, boolean isSelected) {
                // không vẽ viền thô
            }

            @Override
            protected void paintContentBorder(Graphics g, int placement, int selectedIndex) {
                g.setColor(BORDER);
                g.drawLine(0, calculateTabAreaHeight(placement, runCount, maxTabHeight),
                        tabPane.getWidth(), calculateTabAreaHeight(placement, runCount, maxTabHeight));
            }

            @Override
            protected void paintFocusIndicator(Graphics g, int placement,
                    java.awt.Rectangle[] rects, int index, java.awt.Rectangle iconRect,
                    java.awt.Rectangle textRect, boolean isSelected) {
                // bỏ khung nét đứt
            }

            @Override
            protected void paintText(Graphics g, int placement, Font font, FontMetrics metrics,
                    int index, String title, java.awt.Rectangle textRect, boolean isSelected) {
                g.setFont(font);
                g.setColor(isSelected ? TEXT : TEXT_MUTED);
                g.drawString(title, textRect.x, textRect.y + metrics.getAscent());
            }
        });
    }

    /** Tạo nhãn KPI card trên Hub Dashboard. */
    public static JPanel createKpiCard(String title, JLabel valueLabel, Color accentColor) {
        RoundedPanel card = new RoundedPanel(14, SURFACE, BORDER);
        card.setLayout(new java.awt.BorderLayout(0, 4));
        card.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JLabel lblTitle = new JLabel(title);
        lblTitle.setFont(FONT_SMALL.deriveFont(Font.BOLD, 11f));
        lblTitle.setForeground(TEXT_MUTED);

        valueLabel.setFont(FONT_KPI);
        valueLabel.setForeground(accentColor);

        card.add(lblTitle, java.awt.BorderLayout.NORTH);
        card.add(valueLabel, java.awt.BorderLayout.CENTER);
        return card;
    }

    /** Tạo tiêu đề section nhỏ bên trong panel. */
    public static JLabel sectionLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(FONT_SECTION);
        lbl.setForeground(TEXT);
        return lbl;
    }

    public static void addClearBorder(JComponent comp, String title) {
        comp.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                " " + title + " ",
                0, 0, FONT_SMALL.deriveFont(Font.BOLD, 12f), ACCENT));
    }

    private static Color brighten(Color c, int delta) {
        return new Color(
                Math.min(255, c.getRed() + delta),
                Math.min(255, c.getGreen() + delta),
                Math.min(255, c.getBlue() + delta));
    }

    private static Color darken(Color c, int delta) {
        return new Color(
                Math.max(0, c.getRed() - delta),
                Math.max(0, c.getGreen() - delta),
                Math.max(0, c.getBlue() - delta));
    }
}
