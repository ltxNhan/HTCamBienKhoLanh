package monitor;

import model.AlertEvent;
import model.SensorReading;
import model.SensorState;

/**
 * Giao diện lắng nghe sự kiện thời gian thực từ lõi giám sát (UI hoặc Console đăng ký).
 */
public interface MonitorListener {
    void onReadingReceived(SensorReading reading, SensorState state);

    void onSensorStateChanged(SensorState state);

    void onAlertTriggered(AlertEvent event);

    void onSystemLog(String message);
}
