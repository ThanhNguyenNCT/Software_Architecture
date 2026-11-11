package vn.edu.hcmut.tmc.gate;

import java.time.Instant;
import java.util.List;

/**
 * Body của {@code GET /api/kiosk/revocations}. {@code generatedAt}: lúc edge tạo danh sách (RFC 3339).
 * Kiosk làm mới key và danh sách này ít nhất 5 phút một lần khi online; lần làm mới thành công cuối cũ
 * hơn {@code maxConfigAge} (mặc định 24 giờ) thì kiosk từ chối mọi lần quét.
 */
public record Revocations(long version, Instant generatedAt, List<Long> revokedEmployeeIds,
        List<Integer> revokedKeyVersions) {
}
