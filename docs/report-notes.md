# Đồ án Môn Lập trình Mạng (CMP180)
## Đề tài 6: Hệ thống Giám sát Nhiệt độ Kho lạnh (Cold Storage Temperature Monitoring)

---

## 1. Mục tiêu & Yêu cầu đề tài
- Xây dựng các client cảm biến mô phỏng (hoặc thiết bị thật như ESP32/Python) gửi dữ liệu nhiệt độ định kỳ về server qua mạng TCP/IP.
- Server tiếp nhận đồng thời nhiều cảm biến, **lưu trữ dữ liệu** ra file log và **hiển thị thời gian thực** trên giao diện Dashboard (bảng trạng thái + biểu đồ nhiệt độ + lịch sử cảnh báo).
- **Cảnh báo vượt ngưỡng có duy trì thời gian `T`**: chỉ phát cảnh báo khi nhiệt độ nằm ngoài dải `[minTemp, maxTemp]` liên tục ít nhất `T` giây (tránh báo động giả khi mở cửa kho thoáng qua).
- **Phát hiện cảm biến ngừng hoạt động (Offline)**: phát cảnh báo khi một cảm biến không gửi dữ liệu hoặc heartbeat quá thời gian `timeout` giây.

---

## 2. Ánh xạ kiến thức giáo trình CMP180 (TS. Văn Thiên Hoàng)

| Chương / Bài trong CMP180 | Kiến thức áp dụng | Thành phần trong đồ án |
|---|---|---|
| **Bài 1**: Tổng quan lập trình mạng | Mô hình Client/Server, tầng ứng dụng trên nền TCP/IP | Giao thức tầng ứng dụng dạng dòng văn bản (`TEMP`, `PING`, `BYE`) trên cổng TCP `5050` |
| **Bài 2**: Quản lý luồng I/O (`java.io`) | `BufferedReader`, `BufferedWriter`, `PrintWriter`, `InputStreamReader`, `OutputStreamWriter`, `FileOutputStream` (append mode, UTF-8) | `storage/LogWriter.java` ghi file CSV nhiệt độ (`readings-YYYY-MM-DD.csv`), log cảnh báo (`alerts-YYYY-MM-DD.log`) và log hệ thống; `ClientHandler` & `SensorClientSim` đọc/ghi luồng socket |
| **Bài 3**: Lập trình đa tuyến | `Thread`, `Runnable`, `synchronized`, `Thread.sleep()`, `interrupt()` | `net/ClientHandler` (mỗi cảm biến 1 luồng), `monitor/HeartbeatWatcher` (luồng nền kiểm tra timeout mỗi giây), đồng bộ `SensorState`, `AppConfig`, `LogWriter` |
| **Bài 4**: Quản lý địa chỉ mạng | `InetAddress.getByName()`, `InetAddress.getLocalHost()`, `getHostAddress()` | Hiển thị IP lắng nghe của server và IP:port của từng cảm biến kết nối |
| **Bài 5**: Lập trình Socket TCP | `ServerSocket`, `Socket`, `accept()`, `setTcpNoDelay(true)`, `setSoTimeout()`, đóng kết nối an toàn | `net/ColdStorageServer.java`, `net/ClientHandler.java`, `client/src/SensorClientSim.java` |
| **Bài 6**: Server tương tranh (Concurrent Server) | Vòng lặp `accept()` giao mỗi `Socket` cho một luồng `ClientHandler` riêng biệt; `Serializable` cho model | Phục vụ đồng thời nhiều cảm biến không bị nghẽn |

---

## 3. Cấu trúc mã nguồn

```text
cold-storage-cmp180/
├── server/
│   ├── src/
│   │   ├── ServerMain.java                # Điểm khởi chạy Server (Swing UI hoặc --headless)
│   │   ├── config/
│   │   │   └── AppConfig.java             # Cấu hình port, minTemp, maxTemp, T, timeout, đọc/lưu server.properties
│   │   ├── model/
│   │   │   ├── SensorStatus.java          # NORMAL, WARNING_HIGH/LOW, ALERT_HIGH/LOW, OFFLINE
│   │   │   ├── SensorReading.java         # Bản ghi nhiệt độ (Serializable)
│   │   │   ├── SensorState.java           # Trạng thái hiện tại + lịch sử gần nhất (synchronized)
│   │   │   └── AlertEvent.java            # Sự kiện cảnh báo / hồi phục / offline
│   │   ├── net/
│   │   │   ├── ColdStorageServer.java     # ServerSocket lắng nghe và tạo luồng ClientHandler
│   │   │   └── ClientHandler.java         # Xử lý kết nối TCP của từng cảm biến
│   │   ├── monitor/
│   │   │   ├── MonitorListener.java       # Observer callback cho UI & Console
│   │   │   ├── ThresholdEvaluator.java    # Máy trạng thái đánh giá ngưỡng & thời gian T
│   │   │   └── HeartbeatWatcher.java      # Luồng nền phát hiện cảm biến OFFLINE & đếm giờ vượt ngưỡng
│   │   ├── storage/
│   │   │   └── LogWriter.java             # Ghi CSV dữ liệu nhiệt độ & file log cảnh báo (synchronized)
│   │   └── ui/
│   │       ├── DashboardFrame.java        # Lớp JFrame chính — hiển thị cửa sổ "Hệ thống Giám sát Nhiệt độ Kho lạnh — CMP180"
│   │       └── TemperatureChartPanel.java # Lớp JPanel biểu đồ Java2D nhúng trong DashboardFrame
│   └── logs/                              # Tự sinh readings-*.csv, alerts-*.log, system-*.log
├── client/
│   └── src/
│       └── SensorClientSim.java           # Mô phỏng cảm biến (demo 4 cảm biến / đơn lẻ / nhập tay interactive)
├── docs/
│   └── report-notes.md                    # Tài liệu thuyết minh & hướng dẫn demo
├── run-server.ps1                         # Script biên dịch và mở Server Swing Dashboard
└── run-client.ps1                         # Script biên dịch và chạy Client mô phỏng
```

> **Quy ước thống nhất tên lớp & giao diện khi viết báo cáo:**
> - **Tên lớp mã nguồn**: `ui.DashboardFrame` (kế thừa `javax.swing.JFrame`, cài đặt `MonitorListener`) và `ui.TemperatureChartPanel` (kế thừa `javax.swing.JPanel`, thành phần biểu đồ nhúng bên trong `DashboardFrame`).
> - **Tiêu đề cửa sổ thực tế khi chạy**: *"Hệ thống Giám sát Nhiệt độ Kho lạnh — CMP180"* (khởi tạo tại `super("Hệ thống Giám sát Nhiệt độ Kho lạnh — CMP180")` trong `DashboardFrame`).
> - Khi chú thích hình ảnh chụp màn hình trong báo cáo, nên ghi thống nhất theo mẫu:
>   `Hình X.X: Giao diện giám sát thời gian thực (lớp ui.DashboardFrame — cửa sổ "Hệ thống Giám sát Nhiệt độ Kho lạnh — CMP180")`.

---

## 4. Đặc tả giao thức truyền tin (Application Protocol)

Sử dụng **TCP Socket**, mã hóa **UTF-8**, phân tách bản tin bằng ký tự xuống dòng `\n`, phân tách trường bằng dấu `|`:

### 4.1. Bản tin Client -> Server
1. **Gửi nhiệt độ đầy đủ**:
   ```text
   TEMP|<sensorId>|<zone>|<temperature>|<timestampEpochMs>
   ```
   Ví dụ: `TEMP|SENSOR-A1|Kho-Thit|-18.45|1734490000000`
2. **Gửi nhiệt độ rút gọn** (tiện cho thiết bị thật ESP32/Arduino hoặc test thủ công bằng netcat/telnet):
   ```text
   TEMP|<sensorId>|<temperature>
   ```
3. **Gửi nhịp tim (Heartbeat)**:
   ```text
   PING|<sensorId>
   ```
4. **Ngắt kết nối lịch sự**:
   ```text
   BYE|<sensorId>
   ```

### 4.2. Phản hồi Server -> Client
- Khi mới kết nối: `WELCOME|COLD_STORAGE_MONITOR_V1`
- Nhận nhiệt độ hợp lệ: `OK|ACCEPTED|<STATUS>` (ví dụ `OK|ACCEPTED|NORMAL`, `OK|ACCEPTED|WARNING_HIGH`, `OK|ACCEPTED|ALERT_HIGH`)
- Trả lời heartbeat: `OK|PONG`
- Trả lời ngắt kết nối: `OK|BYE`
- Dữ liệu lỗi định dạng / ngoài dải vật lý `[-100..150]°C`: `ERR|<REASON>`

---

## 5. Logic máy trạng thái cảnh báo (`ThresholdEvaluator` & `HeartbeatWatcher`)

1. **Trạng thái `NORMAL`**: `minTemp <= temp <= maxTemp`. Bộ đếm `violationStartMs` được đặt lại.
2. **Trạng thái `WARNING_HIGH` / `WARNING_LOW`**:
   - Nhiệt độ vượt ngưỡng trên (`temp > maxTemp`) hoặc dưới (`temp < minTemp`), nhưng thời gian liên tục `< T` giây.
   - Nếu nhiệt độ quay lại trong `[minTemp, maxTemp]` trước `T` giây -> trở về `NORMAL`, **không phát cảnh báo** (chống nhiễu khi mở cửa kho ngắn).
3. **Trạng thái `ALERT_HIGH` / `ALERT_LOW`**:
   - Duy trì vượt ngưỡng liên tục `>= T` giây -> phát **1 lần** sự kiện `HIGH_TEMP_ALERT` hoặc `LOW_TEMP_ALERT` (mức `CRITICAL`), ghi vào `alerts-*.log`, hiển thị nổi bật và phát tiếng bíp trên Dashboard.
   - Khi nhiệt độ quay về ngưỡng an toàn -> chuyển `NORMAL` và phát sự kiện `TEMP_RECOVERED` (mức `INFO`).
4. **Trạng thái `OFFLINE`**:
   - Luồng nền `HeartbeatWatcher` kiểm tra định kỳ mỗi `1000ms`. Nếu `now - lastSeenMs >= timeout * 1000` -> đánh dấu `OFFLINE`, phát sự kiện `SENSOR_OFFLINE` (mức `CRITICAL`).
   - Khi cảm biến gửi dữ liệu hoặc `PING` trở lại -> phát `SENSOR_ONLINE` (mức `INFO`) và tiếp tục đánh giá nhiệt độ.

---

## 6. Hướng dẫn biên dịch & chạy Demo

### Cách 1: Chạy nhanh bằng PowerShell script
1. Mở Terminal 1 tại `e:\DOANMMT\cold-storage-cmp180` và chạy Server (giao diện Swing):
   ```powershell
   .\run-server.ps1
   ```
2. Mở Terminal 2 và chạy kịch bản mô phỏng 4 cảm biến đồng thời:
   ```powershell
   .\run-client.ps1
   ```
3. Thử chế độ nhập nhiệt độ thủ công (khi giảng viên yêu cầu kiểm tra trực tiếp):
   ```powershell
   .\run-client.ps1 --id SENSOR-LIVE --zone Kho-Demo --mode interactive
   ```

### Cách 2: Biên dịch và chạy thủ công bằng `javac` / `java`
```powershell
# Biên dịch Server
javac -encoding UTF-8 -d server/out server/src/ServerMain.java server/src/config/*.java server/src/model/*.java server/src/storage/*.java server/src/monitor/*.java server/src/net/*.java server/src/ui/*.java

# Chạy Server (Swing UI)
cd server
java -Dfile.encoding=UTF-8 -cp out ServerMain

# Biên dịch & chạy Client (ở terminal khác)
javac -encoding UTF-8 -d client/out client/src/SensorClientSim.java
java -Dfile.encoding=UTF-8 -cp client/out SensorClientSim --host 127.0.0.1 --port 5050 --mode demo
```

### Kịch bản 4 cảm biến trong chế độ `--mode demo`
1. **`SENSOR-A1` (`Kho-Thit`)**: Dao động ổn định quanh `-18.5°C` -> Luôn `NORMAL`.
2. **`SENSOR-B2` (`Kho-HaiSan`)**: Tăng đột biến `-12°C` trong ~4 giây (`< T=10s`) rồi hạ về `-18°C` -> Chỉ vào `WARNING_HIGH`, **không phát cảnh báo giả**.
3. **`SENSOR-C3` (`Kho-Sua`)**: Tăng lên `-10.5°C` liên tục ~18 giây (`>= T=10s`) -> Phát **`HIGH_TEMP_ALERT`**, sau đó hạ nhiệt về `-17.5°C` -> Phát **`TEMP_RECOVERED`**.
4. **`SENSOR-D4` (`Kho-VacXin`)**: Gửi 4 gói bình thường rồi ngừng gửi -> Sau `timeout` giây Server tự động phát **`SENSOR_OFFLINE`**.

---

## 7. Ý tưởng mở rộng (nêu trong phần kết luận báo cáo)
- Kết nối thiết bị thật (ESP32 + cảm biến DS18B20/DHT22) mở TCP socket tới IP server và gửi dòng `TEMP|ESP32-01|Kho-1|-18.2\n`.
- Gửi cảnh báo qua Email / Telegram Bot hoặc phát bản tin UDP Multicast (Bài 8 CMP180) tới nhiều màn hình giám sát trong nhà máy.
- Lưu dữ liệu vào cơ sở dữ liệu (SQLite/MySQL) để thống kê báo cáo nhiệt độ theo tuần/tháng.
