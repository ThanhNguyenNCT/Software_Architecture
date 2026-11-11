package vn.edu.hcmut.tmc.attendance.application;

import java.util.List;
import java.util.UUID;

/** Kết quả nhận một lô; kiosk xóa khỏi outbox các id trong {@code accepted} ∪ {@code duplicates}. */
public record IngestResult(List<UUID> accepted, List<UUID> duplicates, List<Rejected> rejected) {

    /**
     * @param eventId như kiosk gửi (có thể không phải UUID hợp lệ)
     * @param type    URI problem đầy đủ, {@code ProblemTypes.uri(slug).toString()}
     */
    public record Rejected(String eventId, String type, String detail) {
    }
}
