package vn.edu.hcmut.tmc.shared.problem;

import java.net.URI;
import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Slug lỗi RFC 9457 dùng chung giữa backend, kiosk và web portal
 * ({@code type = https://tmc.example/problems/<slug>}). Danh sách, title và HTTP status khớp
 * docs/api/openapi.yaml.
 *
 * <p>{@code qr-malformed}, {@code qr-expired}, {@code signature-invalid}, {@code key-unknown} có hai
 * vai: là {@code rejected[].type} / {@code denyReason} theo từng sự kiện của events:batch (HTTP 200), và
 * là lỗi HTTP 400 của {@code POST /api/kiosk/scan-claims} khi {@code code} không qua kiểm tra ở server.
 */
public final class ProblemTypes {

    public static final String BASE = "https://tmc.example/problems/";

    // Kết quả theo từng sự kiện của events:batch; cũng là 400 của scan-claims
    public static final String QR_MALFORMED = "qr-malformed";
    public static final String QR_EXPIRED = "qr-expired";
    public static final String SIGNATURE_INVALID = "signature-invalid";
    public static final String KEY_UNKNOWN = "key-unknown";

    // Lỗi HTTP
    public static final String CODE_ALREADY_USED = "code-already-used";
    public static final String EMPLOYEE_REVOKED = "employee-revoked";
    public static final String KIOSK_REVOKED = "kiosk-revoked";
    public static final String KIOSK_UNAUTHENTICATED = "kiosk-unauthenticated";
    public static final String BATCH_TOO_LARGE = "batch-too-large";
    public static final String VALIDATION_FAILED = "validation-failed";
    public static final String UNAUTHENTICATED = "unauthenticated";
    public static final String FORBIDDEN = "forbidden";

    private static final Map<String, HttpStatus> STATUS = Map.ofEntries(
            Map.entry(QR_MALFORMED, HttpStatus.BAD_REQUEST),
            Map.entry(QR_EXPIRED, HttpStatus.BAD_REQUEST),
            Map.entry(SIGNATURE_INVALID, HttpStatus.BAD_REQUEST),
            Map.entry(KEY_UNKNOWN, HttpStatus.BAD_REQUEST),
            Map.entry(VALIDATION_FAILED, HttpStatus.BAD_REQUEST),
            Map.entry(BATCH_TOO_LARGE, HttpStatus.BAD_REQUEST),
            Map.entry(UNAUTHENTICATED, HttpStatus.UNAUTHORIZED),
            Map.entry(KIOSK_UNAUTHENTICATED, HttpStatus.UNAUTHORIZED),
            Map.entry(FORBIDDEN, HttpStatus.FORBIDDEN),
            Map.entry(KIOSK_REVOKED, HttpStatus.FORBIDDEN),
            Map.entry(EMPLOYEE_REVOKED, HttpStatus.FORBIDDEN),
            Map.entry(CODE_ALREADY_USED, HttpStatus.CONFLICT));

    private static final Map<String, String> TITLE = Map.ofEntries(
            Map.entry(QR_MALFORMED, "Mã QR sai định dạng"),
            Map.entry(QR_EXPIRED, "Mã QR đã hết hạn"),
            Map.entry(SIGNATURE_INVALID, "Chữ ký không hợp lệ"),
            Map.entry(KEY_UNKNOWN, "Không biết khóa ký"),
            Map.entry(CODE_ALREADY_USED, "Mã QR đã được sử dụng"),
            Map.entry(EMPLOYEE_REVOKED, "Nhân viên đã bị thu hồi quyền"),
            Map.entry(KIOSK_REVOKED, "Kiosk đã bị thu hồi"),
            Map.entry(KIOSK_UNAUTHENTICATED, "Kiosk chưa xác thực"),
            Map.entry(BATCH_TOO_LARGE, "Lô quá lớn"),
            Map.entry(VALIDATION_FAILED, "Dữ liệu không hợp lệ"),
            Map.entry(UNAUTHENTICATED, "Chưa đăng nhập"),
            Map.entry(FORBIDDEN, "Không có quyền"));

    private ProblemTypes() {
    }

    /** URI đầy đủ, dùng cho {@code type} của ProblemDetail và {@code rejected[].type}. */
    public static URI uri(String slug) {
        return URI.create(BASE + slug);
    }

    public static String title(String slug) {
        return TITLE.getOrDefault(slug, slug);
    }

    /** HTTP status khi slug được trả như lỗi HTTP; ném IllegalArgumentException với slug lạ. */
    public static HttpStatus status(String slug) {
        HttpStatus status = STATUS.get(slug);
        if (status == null) {
            throw new IllegalArgumentException(slug + " không phải lỗi HTTP");
        }
        return status;
    }
}
