package vn.edu.hcmut.tmc.qr.api;

import java.time.Instant;

/** Body của {@code GET /api/qr/current}. */
public record QrCodeResponse(String code, long timeStep, Instant expiresAt, int keyVersion, Instant serverTime) {
}
