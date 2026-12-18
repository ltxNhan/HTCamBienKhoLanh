package net;

import config.AppConfig;
import monitor.HeartbeatWatcher;
import monitor.ThresholdEvaluator;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * TCP Server đa tuyến lắng nghe kết nối từ các cảm biến kho lạnh (ServerSocket - CMP180 Bài 5 & 6).
 * Mỗi kết nối được giao cho một ClientHandler chạy trên Thread riêng biệt.
 */
public class ColdStorageServer {
    private final AppConfig config;
    private final ThresholdEvaluator evaluator;
    private final HeartbeatWatcher heartbeatWatcher;
    private final Set<ClientHandler> activeClients = Collections.synchronizedSet(new HashSet<ClientHandler>());
    private final AtomicInteger clientThreadSeq = new AtomicInteger(1);

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running = false;

    public ColdStorageServer(AppConfig config, ThresholdEvaluator evaluator) {
        this.config = config;
        this.evaluator = evaluator;
        this.heartbeatWatcher = new HeartbeatWatcher(evaluator, config);
    }

    public boolean isRunning() {
        return running;
    }

    public int getActiveConnectionCount() {
        return activeClients.size();
    }

    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        int port = config.getPort();
        serverSocket = new ServerSocket(port);
        running = true;

        heartbeatWatcher.start();

        String hostInfo = "127.0.0.1";
        try {
            hostInfo = InetAddress.getLocalHost().getHostAddress();
        } catch (Exception ignored) {
        }
        evaluator.emitSystemLog("ColdStorageServer đang lắng nghe TCP tại " + hostInfo + ":" + port
                + " | Ngưỡng: [" + config.getMinTemp() + "°C .. " + config.getMaxTemp() + "°C], T="
                + config.getViolationDurationSec() + "s, timeout=" + config.getSensorTimeoutSec() + "s");

        acceptThread = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "ColdStorage-Acceptor");
        acceptThread.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket clientSocket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(clientSocket, evaluator, config, this);
                activeClients.add(handler);
                Thread t = new Thread(handler, "ClientHandler-" + clientThreadSeq.getAndIncrement());
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (running) {
                    evaluator.emitSystemLog("Lỗi khi chấp nhận kết nối: " + e.getMessage());
                }
            }
        }
    }

    public void onClientDisconnected(ClientHandler handler) {
        activeClients.remove(handler);
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        heartbeatWatcher.stop();

        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }

        synchronized (activeClients) {
            for (ClientHandler handler : new HashSet<ClientHandler>(activeClients)) {
                handler.closeQuietly();
            }
            activeClients.clear();
        }

        evaluator.emitSystemLog("ColdStorageServer đã dừng hoàn toàn.");
    }
}
