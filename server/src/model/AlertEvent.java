package model;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Sự kiện cảnh báo hoặc phục hồi do hệ thống giám sát phát sinh.
 */
public class AlertEvent {
    public enum Type {
        HIGH_TEMP_ALERT,
        LOW_TEMP_ALERT,
        TEMP_RECOVERED,
        SENSOR_OFFLINE,
        SENSOR_ONLINE
    }

    public enum Severity {
        CRITICAL,
        WARNING,
        INFO
    }

    private final long timestampMs;
    private final String sensorId;
    private final String zone;
    private final Type type;
    private final Severity severity;
    private final double temperature;
    private final boolean hasTemperature;
    private final String message;

    public AlertEvent(long timestampMs, String sensorId, String zone,
                      Type type, Severity severity,
                      double temperature, boolean hasTemperature, String message) {
        this.timestampMs = timestampMs;
        this.sensorId = sensorId;
        this.zone = zone;
        this.type = type;
        this.severity = severity;
        this.temperature = temperature;
        this.hasTemperature = hasTemperature;
        this.message = message;
    }

    public long getTimestampMs() {
        return timestampMs;
    }

    public String getSensorId() {
        return sensorId;
    }

    public String getZone() {
        return zone;
    }

    public Type getType() {
        return type;
    }

    public Severity getSeverity() {
        return severity;
    }

    public double getTemperature() {
        return temperature;
    }

    public boolean hasTemperature() {
        return hasTemperature;
    }

    public String getMessage() {
        return message;
    }

    public String formatLine() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        return String.format("[%s] [%s] [%s] %s (%s) - %s",
                sdf.format(new Date(timestampMs)),
                severity.name(),
                type.name(),
                sensorId,
                zone,
                message);
    }

    @Override
    public String toString() {
        return formatLine();
    }
}
