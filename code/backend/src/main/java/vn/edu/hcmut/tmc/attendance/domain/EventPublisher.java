package vn.edu.hcmut.tmc.attendance.domain;

/**
 * Port đẩy sự kiện từ edge lên trung tâm. Bản hiện thực hiện tại là RabbitMQ có publisher confirm;
 * đổi sang kênh khác không phải sửa use case (DIP, OCP).
 */
public interface EventPublisher {

    /**
     * Trả về khi broker đã xác nhận (publisher confirm) và message đã vào được queue; ném exception nếu
     * chưa chắc đã gửi (nack, hết thời gian chờ, không route được). Gửi lại an toàn: core bỏ bản trùng.
     */
    void publish(RecordedEvent recorded);
}
