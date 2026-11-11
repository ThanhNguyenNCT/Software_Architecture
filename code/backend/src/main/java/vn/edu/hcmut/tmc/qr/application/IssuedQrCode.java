package vn.edu.hcmut.tmc.qr.application;

import java.time.Instant;

/** Kết quả của {@link IssueQrCode}; controller đổi sang DTO của {@code GET /api/qr/current}. */
public record IssuedQrCode(String code, long timeStep, Instant expiresAt, int keyVersion, Instant serverTime) {
}
