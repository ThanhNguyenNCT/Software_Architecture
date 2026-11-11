package vn.edu.hcmut.tmc.attendance.domain;

/**
 * Port đẩy sự kiện từ edge lên trung tâm. Bản hiện thực hiện tại là RabbitMQ có publisher confirm;
 * đổi sang kênh khác không phải sửa use case (DIP, OCP).
 */
public interface EventPublisher {

    /** Trả về khi broker đã xác nhận (publisher confirm); ném exception nếu chưa chắc đã gửi. */
    void publish(AttendanceEvent event);
}
