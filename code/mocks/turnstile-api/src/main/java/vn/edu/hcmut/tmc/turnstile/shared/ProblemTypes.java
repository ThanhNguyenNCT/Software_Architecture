package vn.edu.hcmut.tmc.turnstile.shared;

import java.net.URI;
import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Slug lỗi RFC 9457 của turnstile-mock ({@code type = https://tmc.example/problems/<slug>}), khớp
 * {@code x-tmc-problems} trong docs/api/turnstile-mock.yaml. Cùng cách viết với
 * {@code ProblemTypes} của backend.
 */
public final class ProblemTypes {

    public static final String BASE = "https://tmc.example/problems/";
    public static final String VALIDATION_FAILED = "validation-failed";
    public static final String GATE_UNAVAILABLE = "gate-unavailable";

    private static final Map<String, HttpStatus> STATUS = Map.of(
            VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
            GATE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE);

    private static final Map<String, String> TITLE = Map.of(
            VALIDATION_FAILED, "Dữ liệu không hợp lệ",
            GATE_UNAVAILABLE, "Cổng không phản hồi");

    private ProblemTypes() {
    }

    public static URI uri(String slug) {
        return URI.create(BASE + slug);
    }

    public static String title(String slug) {
        return TITLE.getOrDefault(slug, slug);
    }

    /** HTTP status của slug; ném IllegalArgumentException với slug lạ. */
    public static HttpStatus status(String slug) {
        HttpStatus status = STATUS.get(slug);
        if (status == null) {
            throw new IllegalArgumentException("slug lạ: " + slug);
        }
        return status;
    }
}
