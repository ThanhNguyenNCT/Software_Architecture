package vn.edu.hcmut.tmc.attendance.infrastructure;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.attendance.application.RecordAttendance;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter vào (core): consumer queue {@value AttendanceMessaging#QUEUE}. Lỗi không đẩy lại vô hạn
 * ({@code default-requeue-rejected: false}) mà đi vào dead-letter queue.
 */
@Component
@Profile(Profiles.CORE)
class AttendanceEventListener {

    private final RecordAttendance recordAttendance;

    AttendanceEventListener(RecordAttendance recordAttendance) {
        this.recordAttendance = recordAttendance;
    }

    @RabbitListener(queues = AttendanceMessaging.QUEUE)
    void onEvent(RecordedEvent recorded) {
        recordAttendance.record(recorded);
    }
}
