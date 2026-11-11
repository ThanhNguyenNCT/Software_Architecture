package vn.edu.hcmut.tmc.shared.security;

/**
 * Kiosk đã xác thực bằng X-Kiosk-Key. {@code kioskId} (ví dụ {@code BD-K01}) và {@code gateId} lấy
 * từ bảng edge.kiosk, không bao giờ tin giá trị trong body request.
 */
public record KioskPrincipal(String kioskId, String gateId) {
}
