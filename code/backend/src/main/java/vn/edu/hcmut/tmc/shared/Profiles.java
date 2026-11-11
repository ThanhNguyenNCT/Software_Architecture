package vn.edu.hcmut.tmc.shared;

/** Tên Spring profile cho hai vai của backend. Dùng trong {@code @Profile(Profiles.CORE)}. */
public final class Profiles {

    /** Trung tâm: đăng nhập, ký QR, admin, consumer RabbitMQ ghi core.attendance_event. */
    public static final String CORE = "core";
    /** Mỗi nhà máy: Device API cho kiosk, edge_event + outbox, relay lên RabbitMQ. */
    public static final String EDGE = "edge";
    /** Chạy trên máy dev, trỏ vào PostgreSQL/RabbitMQ của docker compose. */
    public static final String DEV = "dev";

    private Profiles() {
    }
}
