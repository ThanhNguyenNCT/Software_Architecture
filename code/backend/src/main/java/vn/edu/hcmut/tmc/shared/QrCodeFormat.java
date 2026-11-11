package vn.edu.hcmut.tmc.shared;

/**
 * Dạng chuỗi của mã QR v1 (docs/api/qr-format.md), dùng để kiểm tra body request trước khi giải mã.
 * Chỉ kiểm tra hình dạng; giải mã, chữ ký và khóa thuộc module qr.
 */
public final class QrCodeFormat {

    /** {@code v1.<base64url(18 byte payload)>.<base64url(64 byte chữ ký)>}, không padding. */
    public static final String PATTERN = "^v1\\.[A-Za-z0-9_-]{24}\\.[A-Za-z0-9_-]{86}$";
    public static final int LENGTH = 114;

    private QrCodeFormat() {
    }
}
