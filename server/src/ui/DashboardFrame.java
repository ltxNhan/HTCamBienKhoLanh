package ui;

import config.AppConfig;
import model.AlertEvent;
import model.SensorReading;
import model.SensorState;
import model.SensorStatus;
import monitor.MonitorListener;
import monitor.ThresholdEvaluator;
import net.ColdStorageServer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Giao diện Dashboard Java Swing hiển thị trạng thái cảm biến kho lạnh thời gian thực,
 * biểu đồ nhiệt độ, lịch sử cảnh báo và cho phép cấu hình ngưỡng trực tiếp.
 */
public class DashboardFrame extends JFrame implements MonitorListener {
    private final AppConfig config;
    private final ThresholdEvaluator evaluator;
    private final ColdStorageServer server;
    private final File configFile;

    // Header & status widgets
    private JLabel serverStatusLabel;
    private JLabel connCountLabel;
    private JButton startStopBtn;
    private JCheckBox soundCheckBox;

    // Config inputs
    private JTextField minTempField;
    private JTextField maxTempField;
    private JTextField durationField;
    private JTextField timeoutField;

    // KPI cards
    private JLabel kpiTotalValue;
    private JLabel kpiNormalValue;
    private JLabel kpiAlertValue;
    private JLabel kpiOfflineValue;

    // Sensor table
    private DefaultTableModel sensorTableModel;
    private JTable sensorTable;
    private String selectedSensorId = null;

    // Chart
    private TemperatureChartPanel chartPanel;

    // Alert table & System log
    private DefaultTableModel alertTableModel;
    private JTable alertTable;
    private JTextArea systemLogArea;

    private Timer refreshTimer;
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");
    private final SimpleDateFormat dateTimeFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public DashboardFrame(AppConfig config, ThresholdEvaluator evaluator, ColdStorageServer server, File configFile) {
        super("Hệ thống Giám sát Nhiệt độ Kho lạnh — CMP180");
        this.config = config;
        this.evaluator = evaluator;
        this.server = server;
        this.configFile = configFile;

        initComponents();
        evaluator.addListener(this);

        // Làm mới bảng & bộ đếm giây mỗi 1 giây trên Swing EDT
        refreshTimer = new Timer(1000, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refreshDashboard();
            }
        });
        refreshTimer.start();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                refreshTimer.stop();
                server.stop();
            }
        });

        refreshDashboard();
    }

    private void initComponents() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1220, 780);
        setMinimumSize(new Dimension(980, 640));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(8, 8));

        // 1. TOP PANEL: Header + Config Bar + KPI Cards
        JPanel topContainer = new JPanel(new BorderLayout(6, 6));
        topContainer.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
        topContainer.add(buildHeaderBar(), BorderLayout.NORTH);
        topContainer.add(buildConfigBar(), BorderLayout.CENTER);
        topContainer.add(buildKpiStrip(), BorderLayout.SOUTH);
        add(topContainer, BorderLayout.NORTH);

        // 2. CENTER: Split(Sensor Table | Temperature Chart) over Bottom(Alerts + System Log)
        JSplitPane upperSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildSensorTablePanel(), buildChartContainer());
        upperSplit.setResizeWeight(0.56);
        upperSplit.setContinuousLayout(true);

        JTabbedPane bottomTabs = buildBottomTabs();

        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upperSplit, bottomTabs);
        mainSplit.setResizeWeight(0.62);
        mainSplit.setContinuousLayout(true);
        mainSplit.setBorder(BorderFactory.createEmptyBorder(0, 10, 10, 10));

        add(mainSplit, BorderLayout.CENTER);
    }

    private JPanel buildHeaderBar() {
        JPanel panel = new JPanel(new BorderLayout(10, 0));
        panel.setBackground(new Color(15, 23, 42));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));

        JLabel title = new JLabel("COLD STORAGE TEMPERATURE MONITORING (CMP180)");
        title.setForeground(Color.WHITE);
        title.setFont(new Font("SansSerif", Font.BOLD, 16));
        panel.add(title, BorderLayout.WEST);

        JPanel rightPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rightPanel.setOpaque(false);

        serverStatusLabel = new JLabel("SERVER: STOPPED");
        serverStatusLabel.setOpaque(true);
        serverStatusLabel.setBackground(new Color(220, 38, 38));
        serverStatusLabel.setForeground(Color.WHITE);
        serverStatusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        serverStatusLabel.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));

        connCountLabel = new JLabel("TCP Clients: 0");
        connCountLabel.setForeground(new Color(203, 213, 225));
        connCountLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        startStopBtn = new JButton("Dừng Server");
        startStopBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleServer();
            }
        });

        JButton openLogsBtn = new JButton("Mở thư mục Logs");
        openLogsBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openLogsDirectory();
            }
        });

        rightPanel.add(connCountLabel);
        rightPanel.add(serverStatusLabel);
        rightPanel.add(startStopBtn);
        rightPanel.add(openLogsBtn);

        panel.add(rightPanel, BorderLayout.EAST);
        return panel;
    }

    private JPanel buildConfigBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        bar.setBackground(new Color(241, 245, 249));
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225)),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));

        minTempField = new JTextField(String.format(Locale.US, "%.1f", config.getMinTemp()), 5);
        maxTempField = new JTextField(String.format(Locale.US, "%.1f", config.getMaxTemp()), 5);
        durationField = new JTextField(String.valueOf(config.getViolationDurationSec()), 4);
        timeoutField = new JTextField(String.valueOf(config.getSensorTimeoutSec()), 4);

        JButton applyBtn = new JButton("Áp dụng ngưỡng");
        applyBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                applyConfigFromUI();
            }
        });

        soundCheckBox = new JCheckBox("Âm thanh cảnh báo", true);
        soundCheckBox.setOpaque(false);

        bar.add(new JLabel("Ngưỡng Min (°C):"));
        bar.add(minTempField);
        bar.add(new JLabel("Ngưỡng Max (°C):"));
        bar.add(maxTempField);
        bar.add(new JLabel("Thời gian vượt ngưỡng T (s):"));
        bar.add(durationField);
        bar.add(new JLabel("Timeout mất kết nối (s):"));
        bar.add(timeoutField);
        bar.add(applyBtn);
        bar.add(soundCheckBox);

        return bar;
    }

    private JPanel buildKpiStrip() {
        JPanel strip = new JPanel(new GridLayout(1, 4, 10, 0));
        kpiTotalValue = createKpiValueLabel(new Color(30, 41, 59));
        kpiNormalValue = createKpiValueLabel(new Color(22, 163, 74));
        kpiAlertValue = createKpiValueLabel(new Color(220, 38, 38));
        kpiOfflineValue = createKpiValueLabel(new Color(100, 116, 139));

        strip.add(wrapKpiCard("Tổng cảm biến", kpiTotalValue, new Color(226, 232, 240)));
        strip.add(wrapKpiCard("Bình thường", kpiNormalValue, new Color(187, 247, 208)));
        strip.add(wrapKpiCard("Cảnh báo / Vượt ngưỡng", kpiAlertValue, new Color(254, 202, 202)));
        strip.add(wrapKpiCard("Ngừng hoạt động (Offline)", kpiOfflineValue, new Color(226, 232, 240)));
        return strip;
    }

    private JLabel createKpiValueLabel(Color color) {
        JLabel label = new JLabel("0", SwingConstants.LEFT);
        label.setFont(new Font("SansSerif", Font.BOLD, 22));
        label.setForeground(color);
        return label;
    }

    private JPanel wrapKpiCard(String caption, JLabel valueLabel, Color borderColor) {
        JPanel card = new JPanel(new BorderLayout(4, 2));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, 2),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)
        ));
        JLabel cap = new JLabel(caption);
        cap.setFont(new Font("SansSerif", Font.PLAIN, 12));
        cap.setForeground(new Color(71, 85, 105));
        card.add(cap, BorderLayout.NORTH);
        card.add(valueLabel, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildSensorTablePanel() {
        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder("Danh sách cảm biến kho lạnh (nhấn chọn để lọc biểu đồ)"));

        String[] cols = new String[] {
                "Mã cảm biến", "Khu vực", "Nhiệt độ (°C)", "Trạng thái", "Vượt ngưỡng", "Cập nhật cuối", "IP", "Gói tin"
        };
        sensorTableModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        sensorTable = new JTable(sensorTableModel);
        sensorTable.setRowHeight(26);
        sensorTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sensorTable.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 12));
        sensorTable.setFont(new Font("SansSerif", Font.PLAIN, 12));

        // Tô màu theo trạng thái
        sensorTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                String statusText = String.valueOf(table.getValueAt(row, 3));
                if (!isSelected) {
                    if (statusText.startsWith("CẢNH BÁO")) {
                        c.setBackground(new Color(254, 226, 226));
                        c.setForeground(new Color(153, 27, 27));
                    } else if (statusText.contains("MẤT KẾT NỐI")) {
                        c.setBackground(new Color(226, 232, 240));
                        c.setForeground(new Color(71, 85, 105));
                    } else if (statusText.startsWith("Đang")) {
                        c.setBackground(new Color(254, 243, 199));
                        c.setForeground(new Color(146, 64, 14));
                    } else {
                        c.setBackground(Color.WHITE);
                        c.setForeground(new Color(22, 101, 52));
                    }
                }
                if (column == 2 || column == 4 || column == 7) {
                    setHorizontalAlignment(SwingConstants.CENTER);
                } else {
                    setHorizontalAlignment(SwingConstants.LEFT);
                }
                return c;
            }
        });

        sensorTable.getSelectionModel().addListSelectionListener(new ListSelectionListener() {
            @Override
            public void valueChanged(ListSelectionEvent e) {
                if (!e.getValueIsAdjusting()) {
                    int row = sensorTable.getSelectedRow();
                    if (row >= 0 && row < sensorTableModel.getRowCount()) {
                        selectedSensorId = String.valueOf(sensorTableModel.getValueAt(row, 0));
                    } else {
                        selectedSensorId = null;
                    }
                    chartPanel.updateData(new ArrayList<>(evaluator.getAllSensors()), selectedSensorId);
                }
            }
        });

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton showAllBtn = new JButton("Hiện tất cả trên biểu đồ");
        showAllBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                sensorTable.clearSelection();
                selectedSensorId = null;
                chartPanel.updateData(new ArrayList<>(evaluator.getAllSensors()), null);
            }
        });
        footer.add(showAllBtn);

        panel.add(new JScrollPane(sensorTable), BorderLayout.CENTER);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildChartContainer() {
        JPanel container = new JPanel(new BorderLayout());
        container.setBorder(BorderFactory.createTitledBorder("Diễn biến nhiệt độ"));
        chartPanel = new TemperatureChartPanel(config);
        container.add(chartPanel, BorderLayout.CENTER);
        return container;
    }

    private JTabbedPane buildBottomTabs() {
        JTabbedPane tabs = new JTabbedPane();

        // Tab 1: Nhật ký cảnh báo
        JPanel alertPanel = new JPanel(new BorderLayout(4, 4));
        String[] alertCols = new String[] {"Thời gian", "Mức độ", "Loại sự kiện", "Cảm biến", "Khu vực", "Chi tiết"};
        alertTableModel = new DefaultTableModel(alertCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        alertTable = new JTable(alertTableModel);
        alertTable.setRowHeight(24);
        alertTable.getColumnModel().getColumn(0).setPreferredWidth(145);
        alertTable.getColumnModel().getColumn(1).setPreferredWidth(85);
        alertTable.getColumnModel().getColumn(2).setPreferredWidth(135);
        alertTable.getColumnModel().getColumn(3).setPreferredWidth(100);
        alertTable.getColumnModel().getColumn(4).setPreferredWidth(110);
        alertTable.getColumnModel().getColumn(5).setPreferredWidth(460);

        alertTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                String sev = String.valueOf(table.getValueAt(row, 1));
                if (!isSelected) {
                    if ("CRITICAL".equals(sev)) {
                        c.setBackground(new Color(254, 226, 226));
                        c.setForeground(new Color(153, 27, 27));
                    } else if ("WARNING".equals(sev)) {
                        c.setBackground(new Color(254, 243, 199));
                        c.setForeground(new Color(146, 64, 14));
                    } else {
                        c.setBackground(new Color(236, 253, 245));
                        c.setForeground(new Color(6, 95, 70));
                    }
                }
                return c;
            }
        });

        JPanel alertToolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton clearAlertBtn = new JButton("Xóa hiển thị cảnh báo");
        clearAlertBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                alertTableModel.setRowCount(0);
            }
        });
        alertToolbar.add(clearAlertBtn);

        alertPanel.add(new JScrollPane(alertTable), BorderLayout.CENTER);
        alertPanel.add(alertToolbar, BorderLayout.SOUTH);

        // Tab 2: Nhật ký hệ thống
        systemLogArea = new JTextArea();
        systemLogArea.setEditable(false);
        systemLogArea.setFont(new Font("Monospaced", Font.PLAIN, 12));

        tabs.addTab("Lịch sử Cảnh báo", alertPanel);
        tabs.addTab("Nhật ký Hệ thống (TCP/Log)", new JScrollPane(systemLogArea));
        return tabs;
    }

    private void applyConfigFromUI() {
        try {
            double minT = Double.parseDouble(minTempField.getText().trim());
            double maxT = Double.parseDouble(maxTempField.getText().trim());
            int durationT = Integer.parseInt(durationField.getText().trim());
            int timeoutS = Integer.parseInt(timeoutField.getText().trim());

            config.setThresholds(minT, maxT);
            config.setViolationDurationSec(durationT);
            config.setSensorTimeoutSec(timeoutS);
            config.saveToFile(configFile);

            evaluator.emitSystemLog("Cập nhật cấu hình: " + config.toString());
            evaluator.reevaluateAllOnConfigChange();
            refreshDashboard();
            JOptionPane.showMessageDialog(this, "Đã áp dụng và lưu cấu hình mới!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Giá trị cấu hình không hợp lệ: " + ex.getMessage(),
                    "Lỗi cấu hình", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void toggleServer() {
        if (server.isRunning()) {
            server.stop();
        } else {
            try {
                server.start();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, "Không thể khởi động Server: " + ex.getMessage(),
                        "Lỗi mạng", JOptionPane.ERROR_MESSAGE);
            }
        }
        refreshDashboard();
    }

    private void openLogsDirectory() {
        File dir = evaluator.getLogWriter().getLogDirectory();
        try {
            if (!dir.exists()) {
                dir.mkdirs();
            }
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir);
            } else {
                JOptionPane.showMessageDialog(this, "Thư mục log: " + dir.getAbsolutePath());
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Thư mục log: " + dir.getAbsolutePath());
        }
    }

    private void refreshDashboard() {
        // Cập nhật trạng thái server
        if (server.isRunning()) {
            serverStatusLabel.setText("RUNNING ::" + config.getPort());
            serverStatusLabel.setBackground(new Color(22, 163, 74));
            startStopBtn.setText("Dừng Server");
        } else {
            serverStatusLabel.setText("STOPPED");
            serverStatusLabel.setBackground(new Color(220, 38, 38));
            startStopBtn.setText("Khởi động Server");
        }
        connCountLabel.setText("TCP Clients: " + server.getActiveConnectionCount());

        // Cập nhật bảng cảm biến + KPI
        List<SensorState> list = new ArrayList<>(evaluator.getAllSensors());
        Collections.sort(list, new Comparator<SensorState>() {
            @Override
            public int compare(SensorState a, SensorState b) {
                return a.getSensorId().compareToIgnoreCase(b.getSensorId());
            }
        });

        long now = System.currentTimeMillis();
        int total = list.size();
        int normal = 0;
        int alertOrWarn = 0;
        int offline = 0;

        String prevSelected = selectedSensorId;
        sensorTableModel.setRowCount(0);
        int rowToSelect = -1;

        for (int i = 0; i < list.size(); i++) {
            SensorState st = list.get(i);
            SensorStatus status;
            String zone;
            String ip;
            String tempStr;
            String violationStr;
            String lastSeenStr;
            long msgCount;

            synchronized (st) {
                status = st.getStatus();
                zone = st.getZone();
                ip = st.getRemoteAddress();
                tempStr = st.hasTemperature() ? String.format(Locale.US, "%.2f", st.getLastTemperature()) : "--";
                long violSec = st.getViolationElapsedSec(now);
                if (status == SensorStatus.WARNING_HIGH || status == SensorStatus.WARNING_LOW
                        || status == SensorStatus.ALERT_HIGH || status == SensorStatus.ALERT_LOW) {
                    violationStr = violSec + "s / " + config.getViolationDurationSec() + "s";
                } else {
                    violationStr = "-";
                }
                long agoSec = Math.max(0, (now - st.getLastSeenMs()) / 1000L);
                lastSeenStr = timeFmt.format(new Date(st.getLastSeenMs())) + " (" + agoSec + "s trước)";
                msgCount = st.getMessageCount();
            }

            if (status == SensorStatus.NORMAL) {
                normal++;
            } else if (status == SensorStatus.OFFLINE) {
                offline++;
            } else {
                alertOrWarn++;
            }

            sensorTableModel.addRow(new Object[] {
                    st.getSensorId(),
                    zone,
                    tempStr,
                    status.getLabel(),
                    violationStr,
                    lastSeenStr,
                    ip,
                    msgCount
            });

            if (prevSelected != null && prevSelected.equals(st.getSensorId())) {
                rowToSelect = i;
            }
        }

        if (rowToSelect >= 0) {
            sensorTable.setRowSelectionInterval(rowToSelect, rowToSelect);
        }

        kpiTotalValue.setText(String.valueOf(total));
        kpiNormalValue.setText(String.valueOf(normal));
        kpiAlertValue.setText(String.valueOf(alertOrWarn));
        kpiOfflineValue.setText(String.valueOf(offline));

        chartPanel.updateData(list, selectedSensorId);
    }

    @Override
    public void onReadingReceived(SensorReading reading, SensorState state) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                refreshDashboard();
            }
        });
    }

    @Override
    public void onSensorStateChanged(SensorState state) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                refreshDashboard();
            }
        });
    }

    @Override
    public void onAlertTriggered(final AlertEvent event) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                alertTableModel.insertRow(0, new Object[] {
                        dateTimeFmt.format(new Date(event.getTimestampMs())),
                        event.getSeverity().name(),
                        event.getType().name(),
                        event.getSensorId(),
                        event.getZone(),
                        event.getMessage()
                });
                while (alertTableModel.getRowCount() > 300) {
                    alertTableModel.removeRow(alertTableModel.getRowCount() - 1);
                }
                if (event.getSeverity() == AlertEvent.Severity.CRITICAL && soundCheckBox.isSelected()) {
                    Toolkit.getDefaultToolkit().beep();
                }
                refreshDashboard();
            }
        });
    }

    @Override
    public void onSystemLog(final String message) {
        final String line = "[" + dateTimeFmt.format(new Date()) + "] " + message + "\n";
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                systemLogArea.append(line);
                systemLogArea.setCaretPosition(systemLogArea.getDocument().getLength());
            }
        });
    }
}
