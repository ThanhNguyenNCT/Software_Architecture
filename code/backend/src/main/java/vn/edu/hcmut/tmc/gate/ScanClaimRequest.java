package vn.edu.hcmut.tmc.gate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body của {@code POST /api/kiosk/scan-claims}. Giới hạn số khớp payload QR v1 (u32, u16, nonce 8 byte). */
public record ScanClaimRequest(
        @NotNull @Min(1) @Max(4_294_967_295L) Long employeeId,
        @NotNull @Min(0) @Max(4_294_967_295L) Long timeStep,
        @NotNull @Min(0) @Max(65_535) Integer keyVersion,
        @NotNull @Pattern(regexp = "^[A-Za-z0-9_-]{11}$") String nonce,
        @NotNull @Size(min = 1, max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String gateId) {
}
