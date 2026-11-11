package vn.edu.hcmut.tmc.attendance.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Sự kiện quét tại cổng, do kiosk sinh {@code eventId} (UUID) nên gửi lại bao nhiêu lần cũng
 * chỉ ghi một lần (ADR-07). Không phụ thuộc Spring/JPA.
 *
 * @param scannedAt    giờ theo đồng hồ kiosk
 * @param code         chuỗi QR v1 đã quét; với GRANTED, edge đã kiểm chữ ký và khớp các trường bên dưới
 * @param denyReason   null khi GRANTED; khi DENIED là một slug trong ProblemTypes
 */
public record AttendanceEvent(
        UUID eventId,
        String gateId,
        long employeeId,
        Direction direction,
        Instant scannedAt,
        String code,
        long qrTimeStep,
        int keyVersion,
        String nonce,
        ScanResult result,
        String denyReason,
        boolean recordedOffline) {

    public AttendanceEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(gateId, "gateId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(scannedAt, "scannedAt");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(nonce, "nonce");
        Objects.requireNonNull(result, "result");
    }
}
