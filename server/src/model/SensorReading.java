package model;

import java.io.Serializable;

/**
 * Bản ghi nhiệt độ mà cảm biến gửi về server tại một thời điểm.
 */
public class SensorReading implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String sensorId;
    private final String zone;
    private final double temperature;
    private final long sensorTimestampMs;
    private final long receivedAtMs;
    private final String remoteAddress;

    public SensorReading(String sensorId, String zone, double temperature,
                         long sensorTimestampMs, long receivedAtMs, String remoteAddress) {
        this.sensorId = sensorId;
        this.zone = (zone == null || zone.trim().isEmpty()) ? "Default-Zone" : zone.trim();
        this.temperature = temperature;
        this.sensorTimestampMs = sensorTimestampMs;
        this.receivedAtMs = receivedAtMs;
        this.remoteAddress = (remoteAddress == null) ? "unknown" : remoteAddress;
    }

    public String getSensorId() {
        return sensorId;
    }

    public String getZone() {
        return zone;
    }

    public double getTemperature() {
        return temperature;
    }

    public long getSensorTimestampMs() {
        return sensorTimestampMs;
    }

    public long getReceivedAtMs() {
        return receivedAtMs;
    }

    public String getRemoteAddress() {
        return remoteAddress;
    }

    @Override
    public String toString() {
        return String.format("SensorReading{id='%s', zone='%s', temp=%.2f°C, ip='%s'}",
                sensorId, zone, temperature, remoteAddress);
    }
}
