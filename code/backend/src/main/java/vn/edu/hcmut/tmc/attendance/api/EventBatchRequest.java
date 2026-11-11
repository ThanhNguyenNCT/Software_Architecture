package vn.edu.hcmut.tmc.attendance.api;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * Body của {@code POST /api/kiosk/events:batch}. Chỉ kiểm tra cả lô: thiếu {@code events} hoặc lô rỗng
 * -> 400 validation-failed, quá 100 phần tử -> 400 batch-too-large (KioskEventsController). Không dùng
 * {@code @Valid} lên từng phần tử: lỗi của một sự kiện (kể cả sai schema như direction lạ, thiếu code)
 * chỉ đưa sự kiện đó vào {@code rejected[]} với HTTP 200; IngestEventBatch (T43) kiểm tra từng sự kiện.
 *
 * <p>TODO(T43): đổi phần tử thành {@code JsonNode} (rồi tự đổi sang {@link AttendanceEventDto}) để một
 * sự kiện sai kiểu JSON (ví dụ {@code "employeeId":"abc"}) vào {@code rejected[]} thay vì làm Jackson
 * hỏng cả lô với 400. Test nghiệm thu: {@code TmcApplicationTests.wrongJsonTypeInOneEventIsRejectedNotWholeBatch}.
 */
public record EventBatchRequest(@NotNull List<AttendanceEventDto> events) {
}
