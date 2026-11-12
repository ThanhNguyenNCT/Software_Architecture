package vn.edu.hcmut.tmc.qr.domain;

/** Chuỗi không phải mã QR v1 hợp lệ về định dạng (slug {@code qr-malformed}). */
public class MalformedQrException extends RuntimeException {

    public MalformedQrException(String message) {
        super(message);
    }
}
