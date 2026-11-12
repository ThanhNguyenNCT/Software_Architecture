package vn.edu.hcmut.tmc.qr.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Một public key Ed25519 trong keyset (32 byte thô) và quy tắc dùng được của nó.
 *
 * @param status {@code ACTIVE}, {@code RETIRED} hoặc {@code REVOKED}
 */
public record PublicKeyRecord(int keyVersion, byte[] rawKey, String status, Instant notBefore, Instant notAfter) {

    public static final int RAW_KEY_LENGTH = 32;

    public PublicKeyRecord {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(notBefore, "notBefore");
        Objects.requireNonNull(notAfter, "notAfter");
        if (rawKey == null || rawKey.length != RAW_KEY_LENGTH) {
            throw new IllegalArgumentException("public key Ed25519 phải đúng 32 byte");
        }
        rawKey = rawKey.clone();
    }

    @Override
    public byte[] rawKey() {
        return rawKey.clone();
    }

    /**
     * Khóa dùng được cho mã ký ở {@code timeStep} khi và chỉ khi status ∈ {ACTIVE, RETIRED} và
     * notBefore ≤ timeStep × 30 s ≤ notAfter (giờ ký, không phải giờ quét). REVOKED không bao giờ dùng được.
     */
    public boolean usableFor(long timeStep) {
        if (!"ACTIVE".equals(status) && !"RETIRED".equals(status)) {
            return false;
        }
        Instant signedAt = Instant.ofEpochSecond(timeStep * TimeStep.SECONDS);
        return !signedAt.isBefore(notBefore) && !signedAt.isAfter(notAfter);
    }
}
