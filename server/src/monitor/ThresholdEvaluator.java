package monitor;

import config.AppConfig;
import model.AlertEvent;
import model.SensorReading;
import model.SensorState;
import model.SensorStatus;
import storage.LogWriter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bộ đánh giá ngưỡng nhiệt độ và quản lý trạng thái tất cả cảm biến.
 *
 * Quy tắc cảnh báo:
 * - Nhiệt độ hợp lệ nằm trong [minTemp, maxTemp].
 * - Khi vượt ngưỡng (> maxTemp hoặc < minTemp), cảm biến chuyển sang WARNING_HIGH / WARNING_LOW
 *   và bắt đầu đếm thời gian vượt ngưỡng liên tục.
 * - Chỉ phát AlertEvent (ALERT_HIGH / ALERT_LOW) khi vượt ngưỡng liên tục >= T giây
 *   (tránh báo động giả khi mở cửa kho ngắn).
 * - Nếu nhiệt độ quay lại trong ngưỡng trước T giây -> trở về NORMAL, không phát cảnh báo.
 * - Nếu nhiệt độ quay lại trong ngưỡng sau khi đã ALERT -> trở về NORMAL và phát TEMP_RECOVERED.
 */
public class ThresholdEvaluator {
    private static final int MAX_RECENT_ALERTS = 300;

    private final AppConfig config;
    private final LogWriter logWriter;
    private final Map<String, SensorState> sensors = new ConcurrentHashMap<>();
    private final List<MonitorListener> listeners = new CopyOnWriteArrayList<>();
    private final List<AlertEvent> recentAlerts = Collections.synchronizedList(new ArrayList<AlertEvent>());

    public ThresholdEvaluator(AppConfig config, LogWriter logWriter) {
        this.config = config;
        this.logWriter = logWriter;
    }

    public AppConfig getConfig() {
        return config;
    }

    public LogWriter getLogWriter() {
        return logWriter;
    }

    public void addListener(MonitorListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(MonitorListener listener) {
        listeners.remove(listener);
    }

    public Collection<SensorState> getAllSensors() {
        return sensors.values();
    }

    public SensorState getSensor(String sensorId) {
        return sensors.get(sensorId);
    }

    public List<AlertEvent> getRecentAlertsSnapshot() {
        synchronized (recentAlerts) {
            return new ArrayList<>(recentAlerts);
        }
    }

    /**
     * Xử lý một bản ghi nhiệt độ mới nhận được từ cảm biến.
     */
    public SensorStatus processReading(SensorReading reading) {
        long now = reading.getReceivedAtMs();
        SensorState state = getOrCreateSensor(reading.getSensorId(), reading.getZone(), reading.getRemoteAddress(), now);

        AlertEvent onlineEvent = null;
        AlertEvent tempEvent = null;
        SensorStatus newStatus;

        synchronized (state) {
            boolean wasOffline = (state.getStatus() == SensorStatus.OFFLINE);
            state.recordReading(reading);

            if (wasOffline) {
                onlineEvent = new AlertEvent(
                        now,
                        state.getSensorId(),
                        state.getZone(),
                        AlertEvent.Type.SENSOR_ONLINE,
                        AlertEvent.Severity.INFO,
                        reading.getTemperature(),
                        true,
                        String.format(Locale.US, "Cảm biến hoạt động trở lại (%.2f°C)", reading.getTemperature())
                );
            }

            tempEvent = evaluateTemperatureLocked(state, reading.getTemperature(), now);
            newStatus = state.getStatus();
        }

        logWriter.logReading(reading, newStatus);

        if (onlineEvent != null) {
            dispatchAlert(onlineEvent);
        }
        if (tempEvent != null) {
            dispatchAlert(tempEvent);
        }

        for (MonitorListener listener : listeners) {
            listener.onReadingReceived(reading, state);
        }

        return newStatus;
    }

    /**
     * Xử lý gói tin nhịp tim (PING) từ cảm biến.
     */
    public void processHeartbeat(String sensorId, String remoteAddress, long nowMs) {
        SensorState state = getOrCreateSensor(sensorId, null, remoteAddress, nowMs);
        AlertEvent onlineEvent = null;

        synchronized (state) {
            boolean wasOffline = (state.getStatus() == SensorStatus.OFFLINE);
            state.recordHeartbeat(nowMs, remoteAddress);
            if (wasOffline) {
                state.setStatus(SensorStatus.NORMAL);
                state.resetViolation();
                onlineEvent = new AlertEvent(
                        nowMs,
                        state.getSensorId(),
                        state.getZone(),
                        AlertEvent.Type.SENSOR_ONLINE,
                        AlertEvent.Severity.INFO,
                        state.getLastTemperature(),
                        state.hasTemperature(),
                        "Cảm biến gửi heartbeat và hoạt động trở lại"
                );
            }
        }

        if (onlineEvent != null) {
            dispatchAlert(onlineEvent);
        }
        notifyStateChanged(state);
    }

    /**
     * Đánh giá lại các cảm biến đang ở trạng thái WARNING_* theo thời gian thực
     * (do HeartbeatWatcher gọi mỗi giây) để phát cảnh báo ngay khi đủ T giây.
     */
    public void checkPendingViolation(SensorState state, long nowMs) {
        AlertEvent event = null;
        boolean changed = false;

        synchronized (state) {
            if (state.getStatus() == SensorStatus.OFFLINE || !state.hasTemperature()) {
                return;
            }
            if (state.getViolationDirection() != 0 && !state.isTempAlertActive() && state.getViolationStartMs() > 0) {
                long elapsedMs = nowMs - state.getViolationStartMs();
                long thresholdMs = config.getViolationDurationSec() * 1000L;
                if (elapsedMs >= thresholdMs) {
                    state.setTempAlertActive(true);
                    if (state.getViolationDirection() > 0) {
                        state.setStatus(SensorStatus.ALERT_HIGH);
                        event = buildViolationAlert(state, nowMs, true, elapsedMs / 1000L);
                    } else {
                        state.setStatus(SensorStatus.ALERT_LOW);
                        event = buildViolationAlert(state, nowMs, false, elapsedMs / 1000L);
                    }
                    changed = true;
                }
            }
        }

        if (event != null) {
            dispatchAlert(event);
        }
        if (changed) {
            notifyStateChanged(state);
        }
    }

    /**
     * Đánh dấu một cảm biến ngừng hoạt động (OFFLINE) khi quá thời gian timeout.
     */
    public void markOffline(SensorState state, long nowMs, long silentSec) {
        AlertEvent offlineEvent = null;

        synchronized (state) {
            if (state.getStatus() == SensorStatus.OFFLINE) {
                return;
            }
            state.setStatus(SensorStatus.OFFLINE);
            state.resetViolation();
            offlineEvent = new AlertEvent(
                    nowMs,
                    state.getSensorId(),
                    state.getZone(),
                    AlertEvent.Type.SENSOR_OFFLINE,
                    AlertEvent.Severity.CRITICAL,
                    state.getLastTemperature(),
                    state.hasTemperature(),
                    String.format("Không nhận dữ liệu trong %d giây (ngưỡng timeout: %ds) — Cảm biến ngừng hoạt động!",
                            silentSec, config.getSensorTimeoutSec())
            );
        }

        if (offlineEvent != null) {
            dispatchAlert(offlineEvent);
            notifyStateChanged(state);
        }
    }

    /**
     * Đánh giá lại toàn bộ cảm biến đang online khi người dùng thay đổi ngưỡng trên Dashboard.
     */
    public void reevaluateAllOnConfigChange() {
        long now = System.currentTimeMillis();
        for (SensorState state : sensors.values()) {
            AlertEvent event = null;
            boolean changed = false;
            synchronized (state) {
                if (state.getStatus() != SensorStatus.OFFLINE && state.hasTemperature()) {
                    SensorStatus before = state.getStatus();
                    event = evaluateTemperatureLocked(state, state.getLastTemperature(), now);
                    changed = (before != state.getStatus());
                }
            }
            if (event != null) {
                dispatchAlert(event);
            }
            if (changed) {
                notifyStateChanged(state);
            }
        }
    }

    public void emitSystemLog(String message) {
        logWriter.logSystem(message);
        for (MonitorListener listener : listeners) {
            listener.onSystemLog(message);
        }
    }

    private SensorState getOrCreateSensor(String sensorId, String zone, String remoteAddress, long nowMs) {
        SensorState existing = sensors.get(sensorId);
        if (existing != null) {
            return existing;
        }
        SensorState created = new SensorState(sensorId, zone, remoteAddress, nowMs);
        SensorState prev = sensors.putIfAbsent(sensorId, created);
        return (prev != null) ? prev : created;
    }

    private AlertEvent evaluateTemperatureLocked(SensorState state, double temp, long nowMs) {
        double minTemp = config.getMinTemp();
        double maxTemp = config.getMaxTemp();
        long durationThresholdMs = config.getViolationDurationSec() * 1000L;

        int direction = 0;
        if (temp > maxTemp) {
            direction = 1;
        } else if (temp < minTemp) {
            direction = -1;
        }

        if (direction == 0) {
            boolean wasAlert = state.isTempAlertActive();
            state.resetViolation();
            state.setStatus(SensorStatus.NORMAL);
            if (wasAlert) {
                return new AlertEvent(
                        nowMs,
                        state.getSensorId(),
                        state.getZone(),
                        AlertEvent.Type.TEMP_RECOVERED,
                        AlertEvent.Severity.INFO,
                        temp,
                        true,
                        String.format(Locale.US, "Nhiệt độ đã trở về ngưỡng an toàn: %.2f°C (ngưỡng [%.1f°C..%.1f°C])",
                                temp, minTemp, maxTemp)
                );
            }
            return null;
        }

        // Đang vượt ngưỡng: nếu đổi chiều hoặc mới bắt đầu vượt ngưỡng -> đặt lại mốc bắt đầu
        if (state.getViolationDirection() != direction || state.getViolationStartMs() <= 0) {
            state.setViolationDirection(direction);
            state.setViolationStartMs(nowMs);
            state.setTempAlertActive(false);
            state.setStatus(direction > 0 ? SensorStatus.WARNING_HIGH : SensorStatus.WARNING_LOW);
            return null;
        }

        long elapsedMs = nowMs - state.getViolationStartMs();
        if (elapsedMs >= durationThresholdMs) {
            state.setStatus(direction > 0 ? SensorStatus.ALERT_HIGH : SensorStatus.ALERT_LOW);
            if (!state.isTempAlertActive()) {
                state.setTempAlertActive(true);
                return buildViolationAlert(state, nowMs, direction > 0, elapsedMs / 1000L);
            }
        } else {
            state.setStatus(direction > 0 ? SensorStatus.WARNING_HIGH : SensorStatus.WARNING_LOW);
        }
        return null;
    }

    private AlertEvent buildViolationAlert(SensorState state, long nowMs, boolean isHigh, long elapsedSec) {
        double temp = state.getLastTemperature();
        if (isHigh) {
            return new AlertEvent(
                    nowMs,
                    state.getSensorId(),
                    state.getZone(),
                    AlertEvent.Type.HIGH_TEMP_ALERT,
                    AlertEvent.Severity.CRITICAL,
                    temp,
                    true,
                    String.format(Locale.US, "Nhiệt độ %.2f°C vượt ngưỡng trên %.1f°C liên tục %ds (T=%ds)!",
                            temp, config.getMaxTemp(), elapsedSec, config.getViolationDurationSec())
            );
        } else {
            return new AlertEvent(
                    nowMs,
                    state.getSensorId(),
                    state.getZone(),
                    AlertEvent.Type.LOW_TEMP_ALERT,
                    AlertEvent.Severity.CRITICAL,
                    temp,
                    true,
                    String.format(Locale.US, "Nhiệt độ %.2f°C thấp hơn ngưỡng dưới %.1f°C liên tục %ds (T=%ds)!",
                            temp, config.getMinTemp(), elapsedSec, config.getViolationDurationSec())
            );
        }
    }

    private void dispatchAlert(AlertEvent event) {
        synchronized (recentAlerts) {
            recentAlerts.add(event);
            while (recentAlerts.size() > MAX_RECENT_ALERTS) {
                recentAlerts.remove(0);
            }
        }
        logWriter.logAlert(event);
        for (MonitorListener listener : listeners) {
            listener.onAlertTriggered(event);
        }
    }

    private void notifyStateChanged(SensorState state) {
        for (MonitorListener listener : listeners) {
            listener.onSensorStateChanged(state);
        }
    }
}
