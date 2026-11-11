package vn.edu.hcmut.tmc.attendance.api;

/**
 * Một sự kiện như kiosk gửi lên. Kiểu lỏng (String/boxed) có chủ ý để đọc được cả sự kiện sai và
 * trả về {@code rejected[]} kèm đúng {@code eventId}; T43 kiểm tra từng trường rồi đổi sang
 * {@code attendance.domain.AttendanceEvent}.
 *
 * <p>{@code code}: chuỗi QR v1 đã quét (bắt buộc). Với sự kiện {@code result = GRANTED}, edge kiểm lại
 * chữ ký bằng {@code edge.public_key} và đối chiếu employeeId, qrTimeStep, keyVersion, nonce với giá trị
 * giải từ {@code code}: sai chữ ký -> {@code rejected[]} signature-invalid; lệch trường ->
 * {@code rejected[]} validation-failed. Nhờ vậy lộ X-Kiosk-Key thôi không đủ để tạo sự kiện GRANTED giả.
 * Sự kiện DENIED được nhận kể cả khi {@code code} không qua kiểm tra: đó là bản ghi audit của lần quét
 * bị từ chối, employeeId của nó coi là "chưa xác minh".
 */
public record AttendanceEventDto(
        String eventId,
        String gateId,
        Long employeeId,
        String direction,
        String scannedAt,
        String code,
        Long qrTimeStep,
        Integer keyVersion,
        String nonce,
        String result,
        String denyReason,
        Boolean recordedOffline) {
}
