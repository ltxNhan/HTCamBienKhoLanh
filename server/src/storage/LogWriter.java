package storage;

import model.AlertEvent;
import model.SensorReading;
import model.SensorStatus;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Ghi log dữ liệu nhiệt độ (CSV) và lịch sử cảnh báo (.log) ra file.
 * Áp dụng luồng ký tự có vùng đệm (BufferedWriter / OutputStreamWriter / FileOutputStream)
 * và đồng bộ hóa (synchronized) theo giáo trình CMP180 Bài 2 & Bài 3.
 */
public class LogWriter {
    private final File logDirectory;

    public LogWriter(String logDirPath) {
        this.logDirectory = new File(logDirPath);
        if (!this.logDirectory.exists()) {
            this.logDirectory.mkdirs();
        }
    }

    public File getLogDirectory() {
        return logDirectory;
    }

    public synchronized void logReading(SensorReading reading, SensorStatus status) {
        if (!logDirectory.exists()) {
            logDirectory.mkdirs();
        }
        String datePart = new SimpleDateFormat("yyyy-MM-dd").format(new Date(reading.getReceivedAtMs()));
        String isoTime = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS").format(new Date(reading.getReceivedAtMs()));
        File csvFile = new File(logDirectory, "readings-" + datePart + ".csv");
        boolean isNewFile = !csvFile.exists() || csvFile.length() == 0;

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(csvFile, true), StandardCharsets.UTF_8))) {
            if (isNewFile) {
                writer.write("timestamp_ms,iso_time,sensor_id,zone,temperature_c,status,remote_ip");
                writer.newLine();
            }
            String line = String.format(Locale.US, "%d,%s,%s,%s,%.2f,%s,%s",
                    reading.getReceivedAtMs(),
                    isoTime,
                    escapeCsv(reading.getSensorId()),
                    escapeCsv(reading.getZone()),
                    reading.getTemperature(),
                    status.name(),
                    escapeCsv(reading.getRemoteAddress()));
            writer.write(line);
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            System.err.println("[LogWriter] Không thể ghi reading log: " + e.getMessage());
        }
    }

    public synchronized void logAlert(AlertEvent event) {
        if (!logDirectory.exists()) {
            logDirectory.mkdirs();
        }
        String datePart = new SimpleDateFormat("yyyy-MM-dd").format(new Date(event.getTimestampMs()));
        File alertFile = new File(logDirectory, "alerts-" + datePart + ".log");

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(alertFile, true), StandardCharsets.UTF_8))) {
            writer.write(event.formatLine());
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            System.err.println("[LogWriter] Không thể ghi alert log: " + e.getMessage());
        }
    }

    public synchronized void logSystem(String message) {
        if (!logDirectory.exists()) {
            logDirectory.mkdirs();
        }
        long now = System.currentTimeMillis();
        String datePart = new SimpleDateFormat("yyyy-MM-dd").format(new Date(now));
        String timeStr = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(now));
        File sysFile = new File(logDirectory, "system-" + datePart + ".log");

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(sysFile, true), StandardCharsets.UTF_8))) {
            writer.write("[" + timeStr + "] " + message);
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            System.err.println("[LogWriter] Không thể ghi system log: " + e.getMessage());
        }
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
