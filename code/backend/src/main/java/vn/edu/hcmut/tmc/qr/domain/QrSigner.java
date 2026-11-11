package vn.edu.hcmut.tmc.qr.domain;

/**
 * Port ký mã QR (DIP): use case chỉ biết interface này, không biết khóa nằm ở file PKCS#8,
 * HSM hay KMS. Bản hiện thực Ed25519 nằm ở {@code qr.infrastructure}.
 */
public interface QrSigner {

    /** Phiên bản khóa đang dùng để ký; nằm trong payload để kiosk chọn đúng public key. */
    int currentKeyVersion();

    /**
     * Ký phần đầu của mã ({@code "v1." + base64url(payload)}, ASCII) và trả chữ ký thô 64 byte.
     */
    byte[] sign(byte[] signingInput);
}
