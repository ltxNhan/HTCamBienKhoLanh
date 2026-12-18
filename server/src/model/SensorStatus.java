package model;

/**
 * Trạng thái hoạt động hiện tại của một cảm biến kho lạnh.
 */
public enum SensorStatus {
    NORMAL("Bình thường"),
    WARNING_HIGH("Đang vượt ngưỡng cao"),
    WARNING_LOW("Đang dưới ngưỡng thấp"),
    ALERT_HIGH("CẢNH BÁO: Quá nóng"),
    ALERT_LOW("CẢNH BÁO: Quá lạnh"),
    OFFLINE("MẤT KẾT NỐI");

    private final String label;

    SensorStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isAlert() {
        return this == ALERT_HIGH || this == ALERT_LOW || this == OFFLINE;
    }

    public boolean isWarning() {
        return this == WARNING_HIGH || this == WARNING_LOW;
    }
}
