package vn.edu.hcmut.tmc.shared.problem;

import java.util.Map;

/**
 * Lỗi nghiệp vụ mang slug; HTTP status lấy từ {@link ProblemTypes#status(String)}.
 * {@code properties} là trường mở rộng (ví dụ {@code firstKioskId}, {@code firstClaimedAt}).
 */
public class ProblemException extends RuntimeException {

    private final String slug;
    private final Map<String, Object> properties;

    public ProblemException(String slug, String detail) {
        this(slug, detail, Map.of());
    }

    public ProblemException(String slug, String detail, Map<String, Object> properties) {
        super(detail);
        ProblemTypes.status(slug); // chặn slug theo từng sự kiện bị dùng làm lỗi HTTP
        this.slug = slug;
        this.properties = Map.copyOf(properties);
    }

    public String slug() {
        return slug;
    }

    public Map<String, Object> properties() {
        return properties;
    }
}
