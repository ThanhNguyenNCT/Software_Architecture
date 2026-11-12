package vn.edu.hcmut.tmc.qr.domain;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Bước 1–4 của thứ tự xác minh (docs/api/qr-format.md mục 4), dừng ở bước lỗi đầu tiên:
 * parse → tra khóa → chữ ký Ed25519 → cửa sổ ±1 bước. Bước 5 (thu hồi nhân viên) và 6 (claim nonce) cần
 * dữ liệu của edge nên do module gate làm. Java thuần, không phụ thuộc Spring.
 */
public final class QrVerifier {

    public static final String QR_MALFORMED = "qr-malformed";
    public static final String KEY_UNKNOWN = "key-unknown";
    public static final String SIGNATURE_INVALID = "signature-invalid";
    public static final String QR_EXPIRED = "qr-expired";

    /** Tiền tố DER của SubjectPublicKeyInfo cho Ed25519 (RFC 8410); ghép với 32 byte khóa thô. */
    private static final byte[] ED25519_SPKI_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");

    private final KeySet keys;

    public QrVerifier(KeySet keys) {
        this.keys = keys;
    }

    /**
     * @param nowStep bước thời gian hiện tại theo đồng hồ bên xác minh
     * @return kết quả; {@code payload} có mặt từ bước 2 trở đi (kể cả khi lỗi), null khi qr-malformed
     */
    public Result verify(String code, long nowStep) {
        QrCodec.DecodedQr decoded;
        try {
            decoded = QrCodec.decode(code);
        } catch (MalformedQrException e) {
            return new Result(QR_MALFORMED, null);
        }
        QrPayload payload = decoded.payload();

        Optional<PublicKeyRecord> key = keys.find(payload.keyVersion()).filter(k -> k.usableFor(payload.timeStep()));
        if (key.isEmpty()) {
            return new Result(KEY_UNKNOWN, payload);
        }
        if (!signatureValid(key.get(), decoded)) {
            return new Result(SIGNATURE_INVALID, payload);
        }
        if (Math.abs(payload.timeStep() - nowStep) > TimeStep.TOLERANCE) {
            return new Result(QR_EXPIRED, payload);
        }
        return new Result(null, payload);
    }

    private static boolean signatureValid(PublicKeyRecord key, QrCodec.DecodedQr decoded) {
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(toPublicKey(key.rawKey()));
            verifier.update(decoded.signingInput());
            return verifier.verify(decoded.signature());
        } catch (GeneralSecurityException e) {
            // Khóa hỏng hoặc chữ ký không giải được: coi như chữ ký sai, không để lọt thành 500.
            return false;
        }
    }

    static PublicKey toPublicKey(byte[] rawKey) throws GeneralSecurityException {
        byte[] der = new byte[ED25519_SPKI_PREFIX.length + rawKey.length];
        System.arraycopy(ED25519_SPKI_PREFIX, 0, der, 0, ED25519_SPKI_PREFIX.length);
        System.arraycopy(rawKey, 0, der, ED25519_SPKI_PREFIX.length, rawKey.length);
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
    }

    /**
     * @param problem slug lỗi, null khi hợp lệ
     * @param payload đã giải mã; chỉ được tin khi {@code problem} là null hoặc qr-expired (chữ ký đã đúng)
     */
    public record Result(String problem, QrPayload payload) {

        public boolean valid() {
            return problem == null;
        }
    }
}
