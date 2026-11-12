package vn.edu.hcmut.tmc.attendance.application;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceEvent;
import vn.edu.hcmut.tmc.attendance.domain.AttendanceLedger;
import vn.edu.hcmut.tmc.attendance.domain.RecordedEvent;
import vn.edu.hcmut.tmc.attendance.domain.ScanResult;
import vn.edu.hcmut.tmc.audit.AuditLog;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Use case (core): ghi sự kiện nhận từ RabbitMQ vào sổ chấm công trung tâm. Message trùng (edge gửi lại
 * sau khi mất confirm) chỉ được log, message vẫn được ack.
 *
 * <p>Phát hiện một mã dùng hai lần (qr-format.md "Phát hiện khi đồng bộ"): khi ghi mới một sự kiện GRANTED
 * mà sổ đã có sự kiện GRANTED khác cùng (employeeId, qrTimeStep, nonce), ghi audit
 * {@value #CODE_REUSED} trong cùng giao dịch để bảo vệ xử lý (UC-21). Cả hai sự kiện vẫn được lưu: chúng
 * là bằng chứng, không tự xóa.
 */
@Service
@Profile(Profiles.CORE)
public class RecordAttendance {

    public static final String CODE_REUSED = "ATTENDANCE_CODE_REUSED";
    static final String SYSTEM_ACTOR = "system";

    private static final Logger log = LoggerFactory.getLogger(RecordAttendance.class);

    private final AttendanceLedger ledger;
    private final AuditLog auditLog;
    private final JsonMapper json;

    public RecordAttendance(AttendanceLedger ledger, AuditLog auditLog, JsonMapper json) {
        this.ledger = ledger;
        this.auditLog = auditLog;
        this.json = json;
    }

    /** @return true nếu ghi mới, false nếu đã có */
    @Transactional
    public boolean record(RecordedEvent recorded) {
        boolean inserted = ledger.record(recorded);
        if (!inserted) {
            log.debug("Bỏ qua sự kiện trùng {}", recorded.event().eventId());
            return false;
        }
        AttendanceEvent e = recorded.event();
        if (e.result() == ScanResult.GRANTED) {
            List<AttendanceLedger.CodeUse> others = ledger.otherGrantedUses(e);
            if (!others.isEmpty()) {
                log.warn("Mã của nhân viên {} (bước {}) mở cổng {} lần: {} và {}", e.employeeId(), e.qrTimeStep(),
                        others.size() + 1, e.eventId(), others);
                auditLog.record(SYSTEM_ACTOR, CODE_REUSED, "employee:" + e.employeeId(), json.writeValueAsString(Map.of(
                        "employeeId", e.employeeId(),
                        "qrTimeStep", e.qrTimeStep(),
                        "nonce", e.nonce(),
                        "event", Map.of("eventId", e.eventId().toString(), "kioskId", recorded.kioskId(),
                                "gateId", e.gateId(), "recordedOffline", e.recordedOffline()),
                        "earlierEvents", others.stream().map(o -> Map.of("eventId", o.eventId().toString(),
                                "kioskId", String.valueOf(o.kioskId()), "gateId", o.gateId())).toList())));
            }
        }
        return true;
    }
}
