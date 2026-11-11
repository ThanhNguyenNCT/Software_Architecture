package vn.edu.hcmut.tmc.qr.application;

import java.time.Instant;

/** Public key phát cho kiosk; {@code publicKey} là base64url của 32 byte Ed25519 thô. */
public record PublicKeyView(int keyVersion, String alg, String publicKey, Instant notBefore, Instant notAfter,
        String status) {
}
