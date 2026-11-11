package vn.edu.hcmut.tmc.attendance.api;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * Body của {@code POST /api/kiosk/events:batch}. Không dùng {@code @Valid} lên từng phần tử: một sự
 * kiện sai chỉ vào {@code rejected[]}, không làm hỏng cả lô. Quá 100 phần tử -> 400 batch-too-large.
 */
public record EventBatchRequest(@NotNull List<AttendanceEventDto> events) {
}
