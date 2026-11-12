package vn.edu.hcmut.tmc.attendance.api;

import java.util.List;

import jakarta.validation.constraints.NotNull;

import tools.jackson.databind.JsonNode;

/**
 * Body của {@code POST /api/kiosk/events:batch}. Chỉ kiểm tra cả lô: thiếu {@code events} hoặc lô rỗng
 * -> 400 validation-failed, quá 100 phần tử -> 400 batch-too-large (KioskEventsController). Phần tử để
 * dạng {@link JsonNode}: {@link EventParser} kiểm từng sự kiện, sự kiện sai (kể cả sai kiểu JSON như
 * {@code "employeeId":"abc"}) chỉ vào {@code rejected[]} với HTTP 200.
 */
public record EventBatchRequest(@NotNull List<JsonNode> events) {
}
