package vn.edu.hcmut.tmc.qr.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * Mã hóa và giải mã chuỗi QR v1 (docs/api/qr-format.md mục 1–3):
 * {@code v1.<base64url(payload 18 byte)>.<base64url(chữ ký 64 byte)>}, base64url không padding, chuẩn tắc.
 * Không kiểm chữ ký, không biết khóa: chỉ là định dạng.
 */
public final class QrCodec {

    public static final String PREFIX = "v1";
    public static final int SIGNATURE_LENGTH = 64;

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DECODER = Base64.getUrlDecoder();

    private QrCodec() {
    }

    /** Chuỗi được ký: các byte ASCII của {@code "v1." + base64url(payload)}. */
    public static byte[] signingInput(QrPayload payload) {
        return (PREFIX + "." + B64.encodeToString(toBytes(payload))).getBytes(StandardCharsets.US_ASCII);
    }

    /** Ghép chuỗi mã hoàn chỉnh từ payload và chữ ký thô 64 byte. */
    public static String encode(QrPayload payload, byte[] signature) {
        if (signature == null || signature.length != SIGNATURE_LENGTH) {
            throw new IllegalArgumentException("chữ ký phải đúng 64 byte");
        }
        return new String(signingInput(payload), StandardCharsets.US_ASCII) + "." + B64.encodeToString(signature);
    }

    /** base64url của nonce, dạng lưu ở cột {@code nonce} và trường {@code nonce} của API. */
    public static String nonceToString(byte[] nonce) {
        return B64.encodeToString(nonce);
    }

    /**
     * Bước 1 của thứ tự xác minh.
     *
     * @throws MalformedQrException sai số phần, sai tiền tố, base64url không hợp lệ hoặc không chuẩn tắc,
     *                              payload khác 18 byte, chữ ký khác 64 byte
     */
    public static DecodedQr decode(String code) {
        if (code == null) {
            throw new MalformedQrException("mã rỗng");
        }
        String[] parts = code.split("\\.", -1);
        if (parts.length != 3) {
            throw new MalformedQrException("phải có đúng 3 phần");
        }
        if (!PREFIX.equals(parts[0])) {
            throw new MalformedQrException("phiên bản không hỗ trợ");
        }
        byte[] payloadBytes = canonicalDecode(parts[1]);
        byte[] signature = canonicalDecode(parts[2]);
        if (payloadBytes.length != QrPayload.LENGTH) {
            throw new MalformedQrException("payload phải đúng 18 byte");
        }
        if (signature.length != SIGNATURE_LENGTH) {
            throw new MalformedQrException("chữ ký phải đúng 64 byte");
        }
        byte[] signingInput = (parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII);
        return new DecodedQr(fromBytes(payloadBytes), signingInput, signature);
    }

    private static byte[] canonicalDecode(String text) {
        if (text.isEmpty() || !text.chars().allMatch(QrCodec::isBase64UrlChar)) {
            throw new MalformedQrException("base64url không hợp lệ");
        }
        byte[] bytes;
        try {
            bytes = B64_DECODER.decode(text);
        } catch (IllegalArgumentException e) {
            throw new MalformedQrException("base64url không hợp lệ");
        }
        // JDK bỏ qua bit đệm khác 0; mã hóa lại phải ra đúng chuỗi cũ (chuẩn tắc).
        if (!B64.encodeToString(bytes).equals(text)) {
            throw new MalformedQrException("base64url không chuẩn tắc");
        }
        return bytes;
    }

    private static boolean isBase64UrlChar(int c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
    }

    static byte[] toBytes(QrPayload payload) {
        return ByteBuffer.allocate(QrPayload.LENGTH)
                .putInt((int) payload.employeeId())
                .putInt((int) payload.timeStep())
                .putShort((short) payload.keyVersion())
                .put(payload.nonce())
                .array();
    }

    private static QrPayload fromBytes(byte[] bytes) {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        long employeeId = Integer.toUnsignedLong(buf.getInt());
        long timeStep = Integer.toUnsignedLong(buf.getInt());
        int keyVersion = Short.toUnsignedInt(buf.getShort());
        byte[] nonce = Arrays.copyOfRange(bytes, 10, QrPayload.LENGTH);
        return new QrPayload(employeeId, timeStep, keyVersion, nonce);
    }

    /** Kết quả giải mã: payload, đúng các byte đã ký và chữ ký thô. */
    public record DecodedQr(QrPayload payload, byte[] signingInput, byte[] signature) {

        public DecodedQr {
            signingInput = signingInput.clone();
            signature = signature.clone();
        }

        @Override
        public byte[] signingInput() {
            return signingInput.clone();
        }

        @Override
        public byte[] signature() {
            return signature.clone();
        }
    }
}
