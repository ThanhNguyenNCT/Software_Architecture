package vn.edu.hcmut.tmc.attendance.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.EventStore;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;
import vn.edu.hcmut.tmc.qr.QrCheck;
import vn.edu.hcmut.tmc.qr.QrCodeVerifier;
import vn.edu.hcmut.tmc.shared.Profiles;
import vn.edu.hcmut.tmc.shared.problem.ProblemTypes;

/**
 * Use case (edge): nhận lô tối đa {@value #MAX_BATCH} sự kiện từ kiosk, idempotent theo eventId
 * (docs/api/openapi.yaml, {@code POST /api/kiosk/events:batch}).
 *
 * <p>Với từng sự kiện, theo thứ tự: sai schema → rejected validation-failed; {@code gateId} khác cổng của
 * kiosk → validation-failed; sự kiện GRANTED thì xác minh lại {@code code} (chữ ký sai hoặc không tra được
 * khóa → signature-invalid, bốn trường lệch với {@code code} → validation-failed); còn lại ghi
 * edge_event + outbox → accepted hoặc duplicates. Sự kiện DENIED không xác minh lại.
 *
 * <p>Xác minh lại KHÔNG kiểm cửa sổ thời gian: sự kiện ghi offline có thể tới edge sau nhiều giờ, lúc đó mã
 * đã hết hạn theo đồng hồ edge nhưng chữ ký vẫn đúng. {@code qr-expired} vì thế được coi là đạt.
 */
@Service
@Profile(Profiles.EDGE)
public class IngestEventBatch {

    public static final int MAX_BATCH = 100;

    private final EventStore eventStore;
    private final QrCodeVerifier verifier;

    public IngestEventBatch(EventStore eventStore, QrCodeVerifier verifier) {
        this.eventStore = eventStore;
        this.verifier = verifier;
    }

    /**
     * @param items      theo đúng thứ tự trong lô
     * @param kioskId    kiosk đã xác thực bằng X-Kiosk-Key
     * @param kioskGateId cổng của kiosk theo edge.kiosk
     */
    public IngestResult ingest(List<Item> items, String kioskId, String kioskGateId) {
        List<UUID> accepted = new ArrayList<>();
        List<UUID> duplicates = new ArrayList<>();
        List<IngestResult.Rejected> rejected = new ArrayList<>();

        for (Item item : items) {
            switch (item) {
                case Item.Invalid invalid ->
                        rejected.add(reject(invalid.eventId(), ProblemTypes.VALIDATION_FAILED, invalid.detail()));
                case Item.Parsed parsed -> {
                    AttendanceEvent event = parsed.event();
                    Problem problem = check(event, kioskGateId);
                    if (problem != null) {
                        rejected.add(reject(event.eventId().toString(), problem.slug(), problem.detail()));
                    } else if (eventStore.appendWithOutbox(new RecordedEvent(event, kioskId))) {
                        accepted.add(event.eventId());
                    } else {
                        duplicates.add(event.eventId());
                    }
                }
            }
        }
        return new IngestResult(accepted, duplicates, rejected);
    }

    /** @return null nếu đạt. */
    private Problem check(AttendanceEvent event, String kioskGateId) {
        if (!event.gateId().equals(kioskGateId)) {
            return new Problem(ProblemTypes.VALIDATION_FAILED,
                    "gateId " + event.gateId() + " không phải cổng của kiosk này");
        }
        if (event.result() != ScanResult.GRANTED) {
            return null;
        }
        QrCheck qr = verifier.verify(event.code());
        if (!qr.decoded()) {
            return new Problem(ProblemTypes.VALIDATION_FAILED, "code sai định dạng QR v1");
        }
        if (ProblemTypes.KEY_UNKNOWN.equals(qr.problem()) || ProblemTypes.SIGNATURE_INVALID.equals(qr.problem())) {
            return new Problem(ProblemTypes.SIGNATURE_INVALID,
                    "chữ ký của code không xác minh được (" + qr.problem() + ")");
        }
        boolean fieldsMatch = qr.employeeId() == event.employeeId()
                && qr.timeStep() == event.qrTimeStep()
                && qr.keyVersion() == event.keyVersion()
                && Objects.equals(qr.nonce(), event.nonce());
        if (!fieldsMatch) {
            return new Problem(ProblemTypes.VALIDATION_FAILED,
                    "employeeId, qrTimeStep, keyVersion hoặc nonce lệch với code");
        }
        return null;
    }

    private record Problem(String slug, String detail) {
    }

    private static IngestResult.Rejected reject(String eventId, String slug, String detail) {
        return new IngestResult.Rejected(eventId, ProblemTypes.uri(slug).toString(), detail);
    }

    /** Một phần tử của lô sau bước đọc JSON. */
    public sealed interface Item {

        /** Đúng schema, đã đổi sang domain. */
        record Parsed(AttendanceEvent event) implements Item {
        }

        /**
         * Sai schema; không ghi.
         *
         * @param eventId như kiosk gửi, chuỗi rỗng nếu thiếu hoặc không phải chuỗi
         */
        record Invalid(String eventId, String detail) implements Item {
        }
    }
}
