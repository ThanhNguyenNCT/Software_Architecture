package vn.edu.hcmut.tmc.gate;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import vn.edu.hcmut.tmc.shared.QrCodeFormat;

/**
 * Body của {@code POST /api/kiosk/scan-claims}. Chỉ gửi chuỗi QR đã quét: employeeId, timeStep,
 * keyVersion, nonce do server tự giải từ {@code code} (không gửi trùng hai nơi). {@code eventId} là id
 * sự kiện kiosk sẽ ghi cho lần quét này, để phân biệt kiosk thử lại với lần dùng lại mã.
 */
public record ScanClaimRequest(
        @NotNull UUID eventId,
        @NotNull @Pattern(regexp = QrCodeFormat.PATTERN) String code,
        @NotNull @Size(min = 1, max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String gateId) {
}
