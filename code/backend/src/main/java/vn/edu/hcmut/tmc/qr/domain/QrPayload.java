package vn.edu.hcmut.tmc.qr.domain;

/**
 * Payload QR v1, 18 byte big-endian: employeeId u32 | timeStep u32 | keyVersion u16 | nonce 8 byte.
 * Mã hóa/giải mã nhị phân thuộc T42 (xem docs/api/qr-format.md).
 */
public record QrPayload(long employeeId, long timeStep, int keyVersion, byte[] nonce) {

    public static final int LENGTH = 18;
    public static final int NONCE_LENGTH = 8;
    private static final long U32_MAX = 0xFFFF_FFFFL;

    public QrPayload {
        if (employeeId < 0 || employeeId > U32_MAX) {
            throw new IllegalArgumentException("employeeId ngoài khoảng u32");
        }
        if (timeStep < 0 || timeStep > U32_MAX) {
            throw new IllegalArgumentException("timeStep ngoài khoảng u32");
        }
        if (keyVersion < 0 || keyVersion > 0xFFFF) {
            throw new IllegalArgumentException("keyVersion ngoài khoảng u16");
        }
        if (nonce == null || nonce.length != NONCE_LENGTH) {
            throw new IllegalArgumentException("nonce phải đúng 8 byte");
        }
        nonce = nonce.clone();
    }

    @Override
    public byte[] nonce() {
        return nonce.clone();
    }
}
