package vn.edu.hcmut.tmc.qr;

/**
 * API công khai của module qr cho module khác (attendance, gate) ở edge: xác minh một chuỗi QR v1 bước 1–4
 * (parse, tra khóa trong {@code edge.public_key}, chữ ký Ed25519, cửa sổ ±1 bước theo đồng hồ edge).
 * Thu hồi nhân viên và claim nonce không thuộc đây.
 */
public interface QrCodeVerifier {

    QrCheck verify(String code);
}
