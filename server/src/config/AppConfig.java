package config;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

/**
 * Cấu hình trung tâm cho hệ thống giám sát nhiệt độ kho lạnh.
 * Hỗ trợ đọc/lưu file server.properties và cập nhật động từ giao diện (thread-safe).
 */
public class AppConfig {
    private int port = 5050;
    private double minTemp = -22.0;          // Ngưỡng nhiệt độ thấp nhất (°C)
    private double maxTemp = -15.0;          // Ngưỡng nhiệt độ cao nhất (°C)
    private int violationDurationSec = 10;   // Thời gian T (giây) vượt ngưỡng liên tục trước khi cảnh báo
    private int sensorTimeoutSec = 15;       // Thời gian timeout (giây) để phát hiện cảm biến ngừng hoạt động
    private int heartbeatCheckIntervalMs = 1000;
    private int socketReadTimeoutMs = 30000;
    private String logDir = "logs";

    public AppConfig() {
    }

    public synchronized int getPort() {
        return port;
    }

    public synchronized void setPort(int port) {
        if (port < 1024 || port > 65535) {
            throw new IllegalArgumentException("Port phải nằm trong khoảng 1024..65535");
        }
        this.port = port;
    }

    public synchronized double getMinTemp() {
        return minTemp;
    }

    public synchronized double getMaxTemp() {
        return maxTemp;
    }

    public synchronized void setThresholds(double minTemp, double maxTemp) {
        if (minTemp >= maxTemp) {
            throw new IllegalArgumentException("Ngưỡng Min phải nhỏ hơn ngưỡng Max");
        }
        this.minTemp = minTemp;
        this.maxTemp = maxTemp;
    }

    public synchronized int getViolationDurationSec() {
        return violationDurationSec;
    }

    public synchronized void setViolationDurationSec(int violationDurationSec) {
        if (violationDurationSec < 1) {
            throw new IllegalArgumentException("Thời gian duy trì vượt ngưỡng T phải >= 1 giây");
        }
        this.violationDurationSec = violationDurationSec;
    }

    public synchronized int getSensorTimeoutSec() {
        return sensorTimeoutSec;
    }

    public synchronized void setSensorTimeoutSec(int sensorTimeoutSec) {
        if (sensorTimeoutSec < 2) {
            throw new IllegalArgumentException("Timeout cảm biến phải >= 2 giây");
        }
        this.sensorTimeoutSec = sensorTimeoutSec;
    }

    public synchronized int getHeartbeatCheckIntervalMs() {
        return heartbeatCheckIntervalMs;
    }

    public synchronized void setHeartbeatCheckIntervalMs(int heartbeatCheckIntervalMs) {
        if (heartbeatCheckIntervalMs < 200) {
            throw new IllegalArgumentException("Chu kỳ kiểm tra heartbeat phải >= 200ms");
        }
        this.heartbeatCheckIntervalMs = heartbeatCheckIntervalMs;
    }

    public synchronized int getSocketReadTimeoutMs() {
        return socketReadTimeoutMs;
    }

    public synchronized void setSocketReadTimeoutMs(int socketReadTimeoutMs) {
        this.socketReadTimeoutMs = Math.max(1000, socketReadTimeoutMs);
    }

    public synchronized String getLogDir() {
        return logDir;
    }

    public synchronized void setLogDir(String logDir) {
        this.logDir = logDir;
    }

    public synchronized void loadFromFile(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(file)) {
            props.load(fis);
        }
        if (props.containsKey("port")) {
            setPort(Integer.parseInt(props.getProperty("port").trim()));
        }
        double min = props.containsKey("minTemp") ? Double.parseDouble(props.getProperty("minTemp").trim()) : this.minTemp;
        double max = props.containsKey("maxTemp") ? Double.parseDouble(props.getProperty("maxTemp").trim()) : this.maxTemp;
        setThresholds(min, max);
        if (props.containsKey("violationDurationSec")) {
            setViolationDurationSec(Integer.parseInt(props.getProperty("violationDurationSec").trim()));
        }
        if (props.containsKey("sensorTimeoutSec")) {
            setSensorTimeoutSec(Integer.parseInt(props.getProperty("sensorTimeoutSec").trim()));
        }
        if (props.containsKey("logDir")) {
            setLogDir(props.getProperty("logDir").trim());
        }
    }

    public synchronized void saveToFile(File file) throws IOException {
        Properties props = new Properties();
        props.setProperty("port", String.valueOf(port));
        props.setProperty("minTemp", String.valueOf(minTemp));
        props.setProperty("maxTemp", String.valueOf(maxTemp));
        props.setProperty("violationDurationSec", String.valueOf(violationDurationSec));
        props.setProperty("sensorTimeoutSec", String.valueOf(sensorTimeoutSec));
        props.setProperty("logDir", logDir);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            props.store(fos, "Cold Storage Temperature Monitoring Configuration");
        }
    }

    @Override
    public synchronized String toString() {
        return String.format("AppConfig{port=%d, range=[%.1f°C..%.1f°C], T=%ds, timeout=%ds, logDir='%s'}",
                port, minTemp, maxTemp, violationDurationSec, sensorTimeoutSec, logDir);
    }
}
