package net;

import config.AppConfig;
import model.SensorReading;
import model.SensorStatus;
import monitor.ThresholdEvaluator;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * Luồng xử lý riêng cho từng kết nối TCP Client cảm biến (Concurrent Server - CMP180 Bài 5 & 6).
 *
 * Giao thức dòng văn bản (UTF-8):
 * - Client -> Server:
 *     TEMP|<sensorId>|<zone>|<temperature>|<timestampEpochMs>
 *     hoặc rút gọn: TEMP|<sensorId>|<temperature>
 *     PING|<sensorId>
 *     BYE|<sensorId>
 * - Server -> Client:
 *     OK|ACCEPTED|<STATUS>
 *     OK|PONG
 *     OK|BYE
 *     ERR|<REASON>
 */
public class ClientHandler implements Runnable {
    private final Socket socket;
    private final ThresholdEvaluator evaluator;
    private final AppConfig config;
    private final ColdStorageServer server;
    private volatile boolean active = true;

    public ClientHandler(Socket socket, ThresholdEvaluator evaluator, AppConfig config, ColdStorageServer server) {
        this.socket = socket;
        this.evaluator = evaluator;
        this.config = config;
        this.server = server;
    }

    public void closeQuietly() {
        active = false;
        try {
            if (!socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }

    @Override
    public void run() {
        String remoteAddr = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
        evaluator.emitSystemLog("Kết nối mới từ cảm biến: " + remoteAddr);

        try {
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(config.getSocketReadTimeoutMs());

            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter out = new PrintWriter(
                         new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)), true)) {

                out.println("WELCOME|COLD_STORAGE_MONITOR_V1");

                while (active && !socket.isClosed()) {
                    String line;
                    try {
                        line = in.readLine();
                    } catch (SocketTimeoutException timeoutEx) {
                        // Không đóng ngay khi idle nhẹ để cảm biến còn cơ hội gửi lại;
                        // HeartbeatWatcher sẽ chủ động đánh dấu OFFLINE nếu quá sensorTimeoutSec.
                        continue;
                    }

                    if (line == null) {
                        break; // Client đóng kết nối (EOF)
                    }

                    line = line.trim();
                    if (line.isEmpty()) {
                        continue;
                    }

                    String response = handleCommand(line, remoteAddr);
                    out.println(response);

                    if ("OK|BYE".equals(response)) {
                        break;
                    }
                }
            }
        } catch (IOException e) {
            if (active && server.isRunning()) {
                evaluator.emitSystemLog("Ngắt kết nối bất thường từ " + remoteAddr + ": " + e.getMessage());
            }
        } finally {
            closeQuietly();
            server.onClientDisconnected(this);
            evaluator.emitSystemLog("Đã đóng kết nối với " + remoteAddr);
        }
    }

    private String handleCommand(String line, String remoteAddr) {
        String[] parts = line.split("\\|");
        String cmd = parts[0].trim().toUpperCase();

        if ("TEMP".equals(cmd)) {
            return handleTempCommand(parts, remoteAddr);
        } else if ("PING".equals(cmd)) {
            if (parts.length < 2 || parts[1].trim().isEmpty()) {
                return "ERR|MISSING_SENSOR_ID";
            }
            String sensorId = parts[1].trim();
            evaluator.processHeartbeat(sensorId, remoteAddr, System.currentTimeMillis());
            return "OK|PONG";
        } else if ("BYE".equals(cmd) || "EXIT".equals(cmd) || "QUIT".equals(cmd)) {
            return "OK|BYE";
        } else {
            return "ERR|UNKNOWN_COMMAND";
        }
    }

    private String handleTempCommand(String[] parts, String remoteAddr) {
        String sensorId;
        String zone;
        double temperature;
        long sensorTimestampMs = System.currentTimeMillis();

        try {
            if (parts.length == 3) {
                // Dạng rút gọn: TEMP|<sensorId>|<temperature>
                sensorId = parts[1].trim();
                zone = "Default-Zone";
                temperature = Double.parseDouble(parts[2].trim());
            } else if (parts.length >= 4) {
                // Dạng đầy đủ: TEMP|<sensorId>|<zone>|<temperature>[|<timestampEpochMs>]
                sensorId = parts[1].trim();
                zone = parts[2].trim();
                temperature = Double.parseDouble(parts[3].trim());
                if (parts.length >= 5 && !parts[4].trim().isEmpty()) {
                    sensorTimestampMs = Long.parseLong(parts[4].trim());
                }
            } else {
                return "ERR|INVALID_TEMP_FORMAT";
            }
        } catch (NumberFormatException e) {
            return "ERR|INVALID_NUMBER";
        }

        if (sensorId.isEmpty()) {
            return "ERR|EMPTY_SENSOR_ID";
        }
        if (Double.isNaN(temperature) || Double.isInfinite(temperature) || temperature < -100.0 || temperature > 150.0) {
            return "ERR|OUT_OF_PHYSICAL_RANGE";
        }

        SensorReading reading = new SensorReading(
                sensorId,
                zone,
                temperature,
                sensorTimestampMs,
                System.currentTimeMillis(),
                remoteAddr
        );

        SensorStatus status = evaluator.processReading(reading);
        return "OK|ACCEPTED|" + status.name();
    }
}
