package model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Trạng thái thời gian thực và lịch sử gần nhất của một cảm biến.
 * Tất cả các truy cập đều được đồng bộ hóa (synchronized) để an toàn đa luồng.
 */
public class SensorState {
    private static final int MAX_HISTORY_SIZE = 120;

    private final String sensorId;
    private String zone;
    private String remoteAddress;
    private double lastTemperature;
    private boolean hasTemperature;
    private long lastSeenMs;
    private long firstSeenMs;
    private long messageCount;

    private SensorStatus status = SensorStatus.NORMAL;
    private long violationStartMs = -1L;
    private int violationDirection = 0; // +1: vượt ngưỡng cao, -1: dưới ngưỡng thấp, 0: bình thường
    private boolean tempAlertActive = false;

    private final Deque<SensorReading> history = new ArrayDeque<>();

    public SensorState(String sensorId, String zone, String remoteAddress, long nowMs) {
        this.sensorId = sensorId;
        this.zone = (zone == null || zone.trim().isEmpty()) ? "Default-Zone" : zone.trim();
        this.remoteAddress = (remoteAddress == null) ? "unknown" : remoteAddress;
        this.firstSeenMs = nowMs;
        this.lastSeenMs = nowMs;
    }

    public String getSensorId() {
        return sensorId;
    }

    public synchronized String getZone() {
        return zone;
    }

    public synchronized void setZone(String zone) {
        if (zone != null && !zone.trim().isEmpty()) {
            this.zone = zone.trim();
        }
    }

    public synchronized String getRemoteAddress() {
        return remoteAddress;
    }

    public synchronized void setRemoteAddress(String remoteAddress) {
        if (remoteAddress != null && !remoteAddress.trim().isEmpty()) {
            this.remoteAddress = remoteAddress;
        }
    }

    public synchronized double getLastTemperature() {
        return lastTemperature;
    }

    public synchronized boolean hasTemperature() {
        return hasTemperature;
    }

    public synchronized long getLastSeenMs() {
        return lastSeenMs;
    }

    public synchronized void setLastSeenMs(long lastSeenMs) {
        this.lastSeenMs = lastSeenMs;
    }

    public synchronized long getFirstSeenMs() {
        return firstSeenMs;
    }

    public synchronized long getMessageCount() {
        return messageCount;
    }

    public synchronized SensorStatus getStatus() {
        return status;
    }

    public synchronized void setStatus(SensorStatus status) {
        this.status = status;
    }

    public synchronized long getViolationStartMs() {
        return violationStartMs;
    }

    public synchronized void setViolationStartMs(long violationStartMs) {
        this.violationStartMs = violationStartMs;
    }

    public synchronized int getViolationDirection() {
        return violationDirection;
    }

    public synchronized void setViolationDirection(int violationDirection) {
        this.violationDirection = violationDirection;
    }

    public synchronized boolean isTempAlertActive() {
        return tempAlertActive;
    }

    public synchronized void setTempAlertActive(boolean tempAlertActive) {
        this.tempAlertActive = tempAlertActive;
    }

    public synchronized void recordReading(SensorReading reading) {
        this.zone = reading.getZone();
        this.remoteAddress = reading.getRemoteAddress();
        this.lastTemperature = reading.getTemperature();
        this.hasTemperature = true;
        this.lastSeenMs = reading.getReceivedAtMs();
        this.messageCount++;

        history.addLast(reading);
        while (history.size() > MAX_HISTORY_SIZE) {
            history.removeFirst();
        }
    }

    public synchronized void recordHeartbeat(long nowMs, String remoteAddress) {
        this.lastSeenMs = nowMs;
        if (remoteAddress != null) {
            this.remoteAddress = remoteAddress;
        }
        this.messageCount++;
    }

    public synchronized void resetViolation() {
        this.violationStartMs = -1L;
        this.violationDirection = 0;
        this.tempAlertActive = false;
    }

    public synchronized long getViolationElapsedSec(long nowMs) {
        if (violationStartMs <= 0) {
            return 0;
        }
        return Math.max(0, (nowMs - violationStartMs) / 1000L);
    }

    public synchronized List<SensorReading> getHistorySnapshot() {
        return new ArrayList<>(history);
    }
}
