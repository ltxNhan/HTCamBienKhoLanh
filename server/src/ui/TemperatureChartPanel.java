package ui;

import config.AppConfig;
import model.SensorReading;
import model.SensorState;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Biểu đồ nhiệt độ thời gian thực viết bằng Java2D (không cần thư viện ngoài).
 * Hiển thị dải ngưỡng an toàn [minTemp, maxTemp] và đường diễn biến nhiệt độ của các cảm biến.
 */
public class TemperatureChartPanel extends JPanel {
    private static final Color[] SERIES_COLORS = new Color[] {
            new Color(37, 99, 235),   // Blue
            new Color(220, 38, 38),   // Red
            new Color(16, 185, 129),  // Emerald
            new Color(217, 119, 6),   // Amber
            new Color(124, 58, 237),  // Violet
            new Color(8, 145, 178),   // Cyan
            new Color(219, 39, 119)   // Pink
    };

    private final AppConfig config;
    private List<SensorState> sensors = new ArrayList<>();
    private String selectedSensorId = null;

    public TemperatureChartPanel(AppConfig config) {
        this.config = config;
        setPreferredSize(new Dimension(540, 320));
        setBackground(Color.WHITE);
    }

    public void updateData(List<SensorState> sensorStates, String selectedSensorId) {
        this.sensors = new ArrayList<>(sensorStates);
        Collections.sort(this.sensors, new Comparator<SensorState>() {
            @Override
            public int compare(SensorState a, SensorState b) {
                return a.getSensorId().compareToIgnoreCase(b.getSensorId());
            }
        });
        this.selectedSensorId = selectedSensorId;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int width = getWidth();
        int height = getHeight();

        int padLeft = 58;
        int padRight = 24;
        int padTop = 36;
        int padBottom = 48;

        int chartW = Math.max(100, width - padLeft - padRight);
        int chartH = Math.max(80, height - padTop - padBottom);

        // Tiêu đề biểu đồ
        g2.setColor(new Color(30, 41, 59));
        g2.setFont(new Font("SansSerif", Font.BOLD, 13));
        String title = (selectedSensorId == null)
                ? "Biểu đồ nhiệt độ thời gian thực (Tất cả cảm biến)"
                : "Biểu đồ nhiệt độ thời gian thực — Đang chọn: " + selectedSensorId;
        g2.drawString(title, padLeft, 22);

        double minTempCfg = config.getMinTemp();
        double maxTempCfg = config.getMaxTemp();

        // Tìm khoảng thời gian và khoảng nhiệt độ để tự động co giãn trục
        double minVal = minTempCfg - 3.0;
        double maxVal = maxTempCfg + 3.0;
        long minTime = Long.MAX_VALUE;
        long maxTime = Long.MIN_VALUE;

        List<List<SensorReading>> allHistories = new ArrayList<>();
        for (SensorState st : sensors) {
            List<SensorReading> hist = st.getHistorySnapshot();
            allHistories.add(hist);
            for (SensorReading r : hist) {
                if (r.getTemperature() - 1.5 < minVal) {
                    minVal = r.getTemperature() - 1.5;
                }
                if (r.getTemperature() + 1.5 > maxVal) {
                    maxVal = r.getTemperature() + 1.5;
                }
                if (r.getReceivedAtMs() < minTime) {
                    minTime = r.getReceivedAtMs();
                }
                if (r.getReceivedAtMs() > maxTime) {
                    maxTime = r.getReceivedAtMs();
                }
            }
        }

        // Khung nền biểu đồ
        g2.setColor(new Color(248, 250, 252));
        g2.fillRect(padLeft, padTop, chartW, chartH);

        // Vùng an toàn [minTemp, maxTemp]
        int yMaxCfg = mapY(maxTempCfg, minVal, maxVal, padTop, chartH);
        int yMinCfg = mapY(minTempCfg, minVal, maxVal, padTop, chartH);
        int safeTop = Math.max(padTop, Math.min(yMaxCfg, yMinCfg));
        int safeBottom = Math.min(padTop + chartH, Math.max(yMaxCfg, yMinCfg));
        if (safeBottom > safeTop) {
            g2.setColor(new Color(220, 252, 231, 150));
            g2.fillRect(padLeft, safeTop, chartW, safeBottom - safeTop);
        }

        // Lưới ngang và nhãn trục Y
        g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
        int yTicks = 6;
        for (int i = 0; i <= yTicks; i++) {
            double val = minVal + (maxVal - minVal) * i / yTicks;
            int y = mapY(val, minVal, maxVal, padTop, chartH);
            g2.setColor(new Color(226, 232, 240));
            g2.drawLine(padLeft, y, padLeft + chartW, y);
            g2.setColor(new Color(71, 85, 105));
            String label = String.format(Locale.US, "%.1f°", val);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(label, padLeft - fm.stringWidth(label) - 8, y + 4);
        }

        // Đường ngưỡng trên (đỏ nét đứt) và ngưỡng dưới (xanh dương nét đứt)
        Stroke oldStroke = g2.getStroke();
        float[] dash = new float[] {6f, 4f};
        g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, dash, 0f));

        if (yMaxCfg >= padTop && yMaxCfg <= padTop + chartH) {
            g2.setColor(new Color(220, 38, 38));
            g2.drawLine(padLeft, yMaxCfg, padLeft + chartW, yMaxCfg);
            g2.drawString(String.format(Locale.US, "Max %.1f°C", maxTempCfg), padLeft + 6, yMaxCfg - 4);
        }
        if (yMinCfg >= padTop && yMinCfg <= padTop + chartH) {
            g2.setColor(new Color(2, 132, 199));
            g2.drawLine(padLeft, yMinCfg, padLeft + chartW, yMinCfg);
            g2.drawString(String.format(Locale.US, "Min %.1f°C", minTempCfg), padLeft + 6, yMinCfg + 13);
        }
        g2.setStroke(oldStroke);

        // Viền khung biểu đồ
        g2.setColor(new Color(148, 163, 184));
        g2.drawRect(padLeft, padTop, chartW, chartH);

        if (minTime == Long.MAX_VALUE) {
            g2.setColor(new Color(100, 116, 139));
            g2.setFont(new Font("SansSerif", Font.ITALIC, 13));
            String emptyMsg = "Chưa có dữ liệu từ cảm biến. Hãy khởi chạy SensorClientSim để gửi dữ liệu.";
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(emptyMsg, padLeft + Math.max(10, (chartW - fm.stringWidth(emptyMsg)) / 2), padTop + chartH / 2);
            g2.dispose();
            return;
        }

        if (maxTime <= minTime) {
            maxTime = minTime + 1000L;
        }

        // Nhãn trục X (thời gian)
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");
        g2.setFont(new Font("SansSerif", Font.PLAIN, 10));
        g2.setColor(new Color(71, 85, 105));
        int xTicks = 4;
        for (int i = 0; i <= xTicks; i++) {
            long ts = minTime + (maxTime - minTime) * i / xTicks;
            int x = padLeft + (int) Math.round((double) i / xTicks * chartW);
            String tLabel = timeFmt.format(new Date(ts));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(tLabel, Math.min(padLeft + chartW - fm.stringWidth(tLabel), Math.max(padLeft, x - fm.stringWidth(tLabel) / 2)),
                    padTop + chartH + 15);
        }

        // Vẽ từng chuỗi dữ liệu cảm biến
        for (int sIdx = 0; sIdx < sensors.size(); sIdx++) {
            SensorState st = sensors.get(sIdx);
            List<SensorReading> hist = allHistories.get(sIdx);
            if (hist.isEmpty()) {
                continue;
            }
            boolean isHighlighted = (selectedSensorId == null || selectedSensorId.equals(st.getSensorId()));
            Color baseColor = SERIES_COLORS[sIdx % SERIES_COLORS.length];
            Color drawColor = isHighlighted ? baseColor : new Color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), 55);
            float lineWidth = (selectedSensorId != null && selectedSensorId.equals(st.getSensorId())) ? 2.8f : 2.0f;

            g2.setColor(drawColor);
            g2.setStroke(new BasicStroke(lineWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            int prevX = -1;
            int prevY = -1;
            for (SensorReading r : hist) {
                int x = padLeft + (int) Math.round(((double) (r.getReceivedAtMs() - minTime) / (maxTime - minTime)) * chartW);
                int y = mapY(r.getTemperature(), minVal, maxVal, padTop, chartH);
                if (prevX >= 0) {
                    g2.drawLine(prevX, prevY, x, y);
                }
                prevX = x;
                prevY = y;
            }

            // Chấm tròn tại điểm cuối cùng
            if (prevX >= 0) {
                g2.fillOval(prevX - 4, prevY - 4, 8, 8);
            }
        }

        // Chú thích (Legend) ở dưới cùng
        g2.setStroke(oldStroke);
        g2.setFont(new Font("SansSerif", Font.BOLD, 11));
        int lx = padLeft;
        int ly = height - 10;
        for (int sIdx = 0; sIdx < sensors.size(); sIdx++) {
            SensorState st = sensors.get(sIdx);
            Color c = SERIES_COLORS[sIdx % SERIES_COLORS.length];
            String item = st.hasTemperature()
                    ? String.format(Locale.US, "%s (%.1f°C)", st.getSensorId(), st.getLastTemperature())
                    : st.getSensorId();
            FontMetrics fm = g2.getFontMetrics();
            int itemW = fm.stringWidth(item) + 22;
            if (lx + itemW > width - 10) {
                break;
            }
            g2.setColor(c);
            g2.fillRect(lx, ly - 9, 10, 10);
            g2.setColor(new Color(30, 41, 59));
            g2.drawString(item, lx + 14, ly);
            lx += itemW;
        }

        g2.dispose();
    }

    private int mapY(double value, double minVal, double maxVal, int padTop, int chartH) {
        double ratio = (value - minVal) / Math.max(0.001, (maxVal - minVal));
        return padTop + chartH - (int) Math.round(ratio * chartH);
    }
}
