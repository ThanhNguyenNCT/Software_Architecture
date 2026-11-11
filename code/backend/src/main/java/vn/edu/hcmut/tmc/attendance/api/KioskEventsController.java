package vn.edu.hcmut.tmc.attendance.api;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import vn.edu.hcmut.tmc.attendance.application.IngestEventBatch;
import vn.edu.hcmut.tmc.attendance.application.IngestResult;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.problem.ProblemException;
import vn.edu.hcmut.tmc.shared.problem.ProblemTypes;
import vn.edu.hcmut.tmc.shared.security.KioskPrincipal;

/**
 * Device API: kiosk đồng bộ outbox. Lỗi theo từng sự kiện -> HTTP 200, sự kiện đó nằm trong
 * {@code rejected[]}; chỉ lỗi của cả lô mới là 400. Kiosk xóa {@code accepted ∪ duplicates ∪ rejected}
 * khỏi outbox (rejected được log, không gửi lại).
 */
@RestController
@Profile(Profiles.EDGE)
class KioskEventsController {

    private final IngestEventBatch ingestEventBatch;

    KioskEventsController(IngestEventBatch ingestEventBatch) {
        this.ingestEventBatch = ingestEventBatch;
    }

    @PostMapping("/api/kiosk/events:batch")
    IngestResult ingest(@Valid @RequestBody EventBatchRequest request,
            @AuthenticationPrincipal KioskPrincipal kiosk) {
        int size = request.events().size();
        if (size == 0) {
            throw new ProblemException(ProblemTypes.VALIDATION_FAILED, "Lô phải có ít nhất 1 sự kiện.");
        }
        if (size > IngestEventBatch.MAX_BATCH) {
            throw new ProblemException(ProblemTypes.BATCH_TOO_LARGE,
                    "Lô có " + size + " sự kiện, tối đa " + IngestEventBatch.MAX_BATCH + ".");
        }
        // T43: kiểm tra từng AttendanceEventDto (schema, gateId, code: chữ ký + khớp trường), sự kiện sai
        // vào rejected[], sự kiện hợp lệ đổi sang domain.
        List<AttendanceEvent> valid = List.of();
        return ingestEventBatch.ingest(valid, kiosk.kioskId());
    }
}
