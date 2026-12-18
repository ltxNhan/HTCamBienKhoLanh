import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Random;

/**
 * Chương trình mô phỏng Client cảm biến nhiệt độ kho lạnh gửi dữ liệu định kỳ qua TCP Socket.
 *
 * Ví dụ chạy:
 * 1) Chạy kịch bản demo đầy đủ 4 cảm biến đồng thời (mặc định):
 *      java SensorClientSim --host 127.0.0.1 --port 5050 --mode demo
 * 2) Chạy 1 cảm biến cụ thể:
 *      java SensorClientSim --host 127.0.0.1 --port 5050 --id SENSOR-01 --zone Kho-A --mode normal --interval 2000
 *      java SensorClientSim --id SENSOR-02 --zone Kho-B --mode overheat --interval 2000
 *      java SensorClientSim --id SENSOR-03 --zone Kho-C --mode underfreeze --interval 2000
 *      java SensorClientSim --id SENSOR-04 --zone Kho-D --mode offline --stop-after 3
 * 3) Chế độ nhập nhiệt độ thủ công (demo trực tiếp khi bảo vệ đồ án):
 *      java SensorClientSim --id SENSOR-LIVE --zone Kho-Test --mode interactive
 */
public class SensorClientSim {

    public static void main(String[] args) {
        String host = "127.0.0.1";
        int port = 5050;
        String sensorId = null;
        String zone = "Kho-A";
        String mode = "demo";
        int intervalMs = 2000;
        double baseTemp = -18.5;
        int maxPackets = -1; // -1 = vô hạn
        int stopAfter = 4;   // Dùng cho mode=offline

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--host".equalsIgnoreCase(arg) && i + 1 < args.length) {
                host = args[++i];
            } else if ("--port".equalsIgnoreCase(arg) && i + 1 < args.length) {
                port = Integer.parseInt(args[++i]);
            } else if ("--id".equalsIgnoreCase(arg) && i + 1 < args.length) {
                sensorId = args[++i];
            } else if ("--zone".equalsIgnoreCase(arg) && i + 1 < args.length) {
                zone = args[++i];
            } else if ("--mode".equalsIgnoreCase(arg) && i + 1 < args.length) {
                mode = args[++i].toLowerCase(Locale.ROOT);
            } else if ("--interval".equalsIgnoreCase(arg) && i + 1 < args.length) {
                intervalMs = Integer.parseInt(args[++i]);
            } else if ("--base-temp".equalsIgnoreCase(arg) && i + 1 < args.length) {
                baseTemp = Double.parseDouble(args[++i]);
            } else if ("--count".equalsIgnoreCase(arg) && i + 1 < args.length) {
                maxPackets = Integer.parseInt(args[++i]);
            } else if ("--stop-after".equalsIgnoreCase(arg) && i + 1 < args.length) {
                stopAfter = Integer.parseInt(args[++i]);
            } else if ("--help".equalsIgnoreCase(arg) || "-h".equalsIgnoreCase(arg)) {
                printUsage();
                return;
            }
        }

        if ("demo".equals(mode) && sensorId == null) {
            runDemoFleet(host, port, intervalMs, maxPackets);
            return;
        }

        if (sensorId == null) {
            sensorId = "SENSOR-01";
        }

        if ("interactive".equals(mode)) {
            runInteractive(host, port, sensorId, zone);
        } else {
            SensorWorker worker = new SensorWorker(host, port, sensorId, zone, mode, intervalMs, baseTemp, maxPackets, stopAfter);
            worker.run();
        }
    }

    private static void printUsage() {
        System.out.println("Sử dụng: java SensorClientSim [tùy chọn]");
        System.out.println("  --host <ip>         Địa chỉ server (mặc định: 127.0.0.1)");
        System.out.println("  --port <port>       Cổng TCP server (mặc định: 5050)");
        System.out.println("  --mode <mode>       demo | normal | overheat | underfreeze | spike | offline | interactive");
        System.out.println("  --id <sensorId>     Mã cảm biến (ví dụ: SENSOR-01)");
        System.out.println("  --zone <zone>       Tên khu vực kho (ví dụ: Kho-Thit)");
        System.out.println("  --interval <ms>     Chu kỳ gửi dữ liệu (mặc định: 2000ms)");
        System.out.println("  --base-temp <degC>  Nhiệt độ cơ sở (mặc định: -18.5)");
        System.out.println("  --count <n>         Số gói tin tối đa gửi đi (-1 = chạy liên tục)");
        System.out.println("  --stop-after <n>    (mode=offline) Ngừng gửi sau n gói tin");
    }

    /**
     * Khởi chạy đồng thời 4 cảm biến mô phỏng toàn bộ tình huống trong đề tài.
     */
    private static void runDemoFleet(String host, int port, int intervalMs, int maxPackets) {
        System.out.println("=================================================================");
        System.out.println(" KHỞI CHẠY MÔ PHỎNG 4 CẢM BIẾN KHO LẠNH -> " + host + ":" + port);
        System.out.println(" 1) SENSOR-A1 (Kho-Thit)   : Hoạt động ổn định (~ -18.5°C)");
        System.out.println(" 2) SENSOR-B2 (Kho-HaiSan) : Mở cửa kho thoáng qua (vượt ngưỡng < T, không báo động)");
        System.out.println(" 3) SENSOR-C3 (Kho-Sua)    : Vượt ngưỡng kéo dài (>= T) -> Cảnh báo -> Hồi phục");
        System.out.println(" 4) SENSOR-D4 (Kho-VacXin) : Ngừng gửi sau 4 gói -> Server phát hiện OFFLINE");
        System.out.println("=================================================================");

        Thread t1 = new Thread(new SensorWorker(host, port, "SENSOR-A1", "Kho-Thit", "normal", intervalMs, -18.5, maxPackets, 4), "Sim-A1");
        Thread t2 = new Thread(new SensorWorker(host, port, "SENSOR-B2", "Kho-HaiSan", "spike", intervalMs, -18.0, maxPackets, 4), "Sim-B2");
        Thread t3 = new Thread(new SensorWorker(host, port, "SENSOR-C3", "Kho-Sua", "overheat", intervalMs, -17.5, maxPackets, 4), "Sim-C3");
        Thread t4 = new Thread(new SensorWorker(host, port, "SENSOR-D4", "Kho-VacXin", "offline", intervalMs, -19.0, maxPackets, 4), "Sim-D4");

        t1.start();
        t2.start();
        t3.start();
        t4.start();

        try {
            t1.join();
            t2.join();
            t3.join();
            t4.join();
        } catch (InterruptedException ignored) {
        }
    }

    private static void runInteractive(String host, int port, String sensorId, String zone) {
        System.out.println("Chế độ tương tác cho " + sensorId + " (" + zone + ") -> " + host + ":" + port);
        System.out.println("Nhập nhiệt độ (vd: -18.5 hoặc -10.0), 'ping' để gửi heartbeat, hoặc 'quit' để thoát:");

        try (Socket socket = new Socket(InetAddress.getByName(host), port);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)), true);
             BufferedReader userIn = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {

            String welcome = in.readLine();
            System.out.println("[Server] " + welcome);

            while (true) {
                System.out.print(sensorId + " > ");
                String input = userIn.readLine();
                if (input == null) {
                    break;
                }
                input = input.trim();
                if (input.isEmpty()) {
                    continue;
                }
                if ("quit".equalsIgnoreCase(input) || "exit".equalsIgnoreCase(input)) {
                    out.println("BYE|" + sensorId);
                    System.out.println("[Server] " + in.readLine());
                    break;
                } else if ("ping".equalsIgnoreCase(input)) {
                    out.println("PING|" + sensorId);
                    System.out.println("[Server] " + in.readLine());
                } else {
                    try {
                        double temp = Double.parseDouble(input);
                        String payload = String.format(Locale.US, "TEMP|%s|%s|%.2f|%d",
                                sensorId, zone, temp, System.currentTimeMillis());
                        out.println(payload);
                        System.out.println("[Server] " + in.readLine());
                    } catch (NumberFormatException e) {
                        System.out.println("Vui lòng nhập số nhiệt độ hợp lệ, 'ping' hoặc 'quit'.");
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Lỗi kết nối TCP tới server: " + e.getMessage());
        }
    }

    private static class SensorWorker implements Runnable {
        private final String host;
        private final int port;
        private final String sensorId;
        private final String zone;
        private final String mode;
        private final int intervalMs;
        private final double baseTemp;
        private final int maxPackets;
        private final int stopAfter;
        private final Random random = new Random();

        SensorWorker(String host, int port, String sensorId, String zone, String mode,
                     int intervalMs, double baseTemp, int maxPackets, int stopAfter) {
            this.host = host;
            this.port = port;
            this.sensorId = sensorId;
            this.zone = zone;
            this.mode = mode;
            this.intervalMs = Math.max(200, intervalMs);
            this.baseTemp = baseTemp;
            this.maxPackets = maxPackets;
            this.stopAfter = Math.max(1, stopAfter);
        }

        @Override
        public void run() {
            try (Socket socket = new Socket(InetAddress.getByName(host), port);
                 BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter out = new PrintWriter(new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)), true)) {

                String welcome = in.readLine();
                System.out.println("[" + sensorId + "] Đã kết nối server (" + welcome + ")");

                int step = 0;
                while (maxPackets < 0 || step < maxPackets) {
                    step++;

                    if ("offline".equals(mode) && step > stopAfter) {
                        System.out.println("[" + sensorId + "] Mô phỏng ngừng hoạt động (ngừng gửi dữ liệu)!");
                        break;
                    }

                    double temp = computeTemperature(step);
                    String msg = String.format(Locale.US, "TEMP|%s|%s|%.2f|%d",
                            sensorId, zone, temp, System.currentTimeMillis());
                    out.println(msg);

                    String reply = in.readLine();
                    if (reply == null) {
                        System.out.println("[" + sensorId + "] Server đã đóng kết nối.");
                        break;
                    }
                    System.out.printf(Locale.US, "[%s] #%02d Gửi %.2f°C -> %s%n", sensorId, step, temp, reply);

                    Thread.sleep(intervalMs);
                }

                if (!"offline".equals(mode)) {
                    out.println("BYE|" + sensorId);
                    in.readLine();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException e) {
                System.err.println("[" + sensorId + "] Lỗi kết nối tới " + host + ":" + port + " - " + e.getMessage());
            }
        }

        private double computeTemperature(int step) {
            double jitter = (random.nextDouble() - 0.5) * 0.8;
            if ("normal".equals(mode)) {
                return baseTemp + jitter;
            } else if ("spike".equals(mode)) {
                // Cứ mỗi chu kỳ 12 bước, tăng đột biến 2 bước (~4s < T=10s) rồi hạ ngay -> không gây báo động giả
                int phase = (step - 1) % 12;
                if (phase == 3 || phase == 4) {
                    return -12.0 + jitter;
                }
                return baseTemp + jitter;
            } else if ("overheat".equals(mode)) {
                // 3 bước bình thường -> 9 bước vượt ngưỡng cao (~18s >= T=10s) -> 6 bước hồi phục
                int phase = (step - 1) % 18;
                if (phase >= 3 && phase <= 11) {
                    return -10.5 + jitter;
                }
                return baseTemp + jitter;
            } else if ("underfreeze".equals(mode)) {
                // 2 bước bình thường -> vượt ngưỡng dưới (-26°C) kéo dài
                int phase = (step - 1) % 16;
                if (phase >= 2 && phase <= 10) {
                    return -26.0 + jitter;
                }
                return baseTemp + jitter;
            }
            return baseTemp + jitter;
        }
    }
}
