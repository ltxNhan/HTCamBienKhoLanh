package monitor;

import config.AppConfig;
import model.SensorState;
import model.SensorStatus;

/**
 * Luồng nền (Runnable) định kỳ kiểm tra nhịp tim (heartbeat) của tất cả cảm biến.
 * - Phát hiện cảm biến ngừng hoạt động khi quá thời gian sensorTimeoutSec không gửi dữ liệu.
 * - Kiểm tra liên tục thời gian vượt ngưỡng T cho các cảm biến đang ở trạng thái WARNING.
 */
public class HeartbeatWatcher implements Runnable {
    private final ThresholdEvaluator evaluator;
    private final AppConfig config;
    private volatile boolean running = true;
    private Thread workerThread;

    public HeartbeatWatcher(ThresholdEvaluator evaluator, AppConfig config) {
        this.evaluator = evaluator;
        this.config = config;
    }

    public void start() {
        running = true;
        workerThread = new Thread(this, "HeartbeatWatcher");
        workerThread.setDaemon(true);
        workerThread.start();
    }

    public void stop() {
        running = false;
        if (workerThread != null) {
            workerThread.interrupt();
        }
    }

    @Override
    public void run() {
        evaluator.emitSystemLog("HeartbeatWatcher đã khởi động (timeout=" + config.getSensorTimeoutSec() + "s)");
        while (running) {
            try {
                long now = System.currentTimeMillis();
                long timeoutMs = config.getSensorTimeoutSec() * 1000L;

                for (SensorState state : evaluator.getAllSensors()) {
                    long lastSeen;
                    SensorStatus currentStatus;
                    synchronized (state) {
                        lastSeen = state.getLastSeenMs();
                        currentStatus = state.getStatus();
                    }

                    long silentMs = now - lastSeen;
                    if (silentMs >= timeoutMs) {
                        if (currentStatus != SensorStatus.OFFLINE) {
                            evaluator.markOffline(state, now, silentMs / 1000L);
                        }
                    } else {
                        evaluator.checkPendingViolation(state, now);
                    }
                }

                Thread.sleep(config.getHeartbeatCheckIntervalMs());
            } catch (InterruptedException e) {
                if (!running) {
                    break;
                }
            } catch (Exception e) {
                evaluator.emitSystemLog("Lỗi trong HeartbeatWatcher: " + e.getMessage());
            }
        }
        evaluator.emitSystemLog("HeartbeatWatcher đã dừng.");
    }
}
