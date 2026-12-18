import config.AppConfig;
import model.AlertEvent;
import model.SensorReading;
import model.SensorState;
import monitor.MonitorListener;
import monitor.ThresholdEvaluator;
import net.ColdStorageServer;
import storage.LogWriter;
import ui.DashboardFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Điểm khởi chạy chính của Cold Storage Monitoring Server.
 *
 * Cách chạy:
 * - Chế độ mặc định (có giao diện Swing):
 *     java -cp out ServerMain
 * - Chế độ dòng lệnh không giao diện (phù hợp test tự động / chạy nền):
 *     java -cp out ServerMain --headless --port 5050 --min -22 --max -15 --T 10 --timeout 15
 */
public class ServerMain {
    public static void main(String[] args) {
        AppConfig config = new AppConfig();
        File configFile = new File("server.properties");
        try {
            config.loadFromFile(configFile);
        } catch (Exception e) {
            System.err.println("Không đọc được server.properties, dùng cấu hình mặc định: " + e.getMessage());
        }

        boolean headless = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--headless".equalsIgnoreCase(arg)) {
                headless = true;
            } else if ("--port".equalsIgnoreCase(arg) && i + 1 < args.length) {
                config.setPort(Integer.parseInt(args[++i]));
            } else if ("--min".equalsIgnoreCase(arg) && i + 1 < args.length) {
                config.setThresholds(Double.parseDouble(args[++i]), config.getMaxTemp());
            } else if ("--max".equalsIgnoreCase(arg) && i + 1 < args.length) {
                config.setThresholds(config.getMinTemp(), Double.parseDouble(args[++i]));
            } else if ("--T".equalsIgnoreCase(arg) && i + 1 < args.length) {
                config.setViolationDurationSec(Integer.parseInt(args[++i]));
            } else if ("--timeout".equalsIgnoreCase(arg) && i + 1 < args.length) {
                config.setSensorTimeoutSec(Integer.parseInt(args[++i]));
            } else if ("--log-dir".equalsIgnoreCase(arg) && i + 1 < args.length) {
                config.setLogDir(args[++i]);
            }
        }

        LogWriter logWriter = new LogWriter(config.getLogDir());
        final ThresholdEvaluator evaluator = new ThresholdEvaluator(config, logWriter);
        final ColdStorageServer server = new ColdStorageServer(config, evaluator);

        // Luôn gắn listener in ra console để tiện theo dõi cả khi mở UI lẫn headless
        evaluator.addListener(new ConsoleMonitorListener());

        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                server.stop();
            }
        }, "Server-ShutdownHook"));

        try {
            server.start();
        } catch (IOException e) {
            System.err.println("Lỗi khởi động ColdStorageServer: " + e.getMessage());
            System.exit(1);
        }

        if (!headless) {
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    try {
                        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                    } catch (Exception ignored) {
                    }
                    DashboardFrame frame = new DashboardFrame(config, evaluator, server, configFile);
                    frame.setVisible(true);
                }
            });
        } else {
            System.out.println("Server đang chạy ở chế độ --headless. Nhấn Ctrl+C để dừng.");
        }
    }

    private static class ConsoleMonitorListener implements MonitorListener {
        private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss");

        @Override
        public void onReadingReceived(SensorReading reading, SensorState state) {
            System.out.printf(Locale.US, "[%s] DATA  %s (%s): %.2f°C | Status=%s%n",
                    fmt.format(new Date(reading.getReceivedAtMs())),
                    reading.getSensorId(),
                    reading.getZone(),
                    reading.getTemperature(),
                    state.getStatus().name());
        }

        @Override
        public void onSensorStateChanged(SensorState state) {
            // Đã log qua alert / reading
        }

        @Override
        public void onAlertTriggered(AlertEvent event) {
            System.out.println(">>> ALERT " + event.formatLine());
        }

        @Override
        public void onSystemLog(String message) {
            System.out.println("[" + fmt.format(new Date()) + "] SYS   " + message);
        }
    }
}
