package vn.edu.hcmut.tmc.attendance.api;

/**
 * Một sự kiện như kiosk gửi lên. Kiểu lỏng (String/boxed) có chủ ý để đọc được cả sự kiện sai và
 * trả về {@code rejected[]} kèm đúng {@code eventId}; T43 kiểm tra từng trường rồi đổi sang
 * {@code attendance.domain.AttendanceEvent}.
 */
public record AttendanceEventDto(
        String eventId,
        String gateId,
        Long employeeId,
        String direction,
        String scannedAt,
        Long qrTimeStep,
        Integer keyVersion,
        String nonce,
        String result,
        String denyReason,
        Boolean recordedOffline) {
}
