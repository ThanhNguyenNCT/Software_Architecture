package vn.edu.hcmut.tmc.turnstile.gate;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Trạng thái từng cổng trong bộ nhớ. Trạng thái {@code OPEN}/{@code CLOSED} tính lười theo giờ hiện tại, không
 * cần bộ hẹn giờ. Map không giới hạn: chấp nhận vì mock chỉ chạy trong LAN demo (spec mục 7, 12).
 */
@Component
public class GateStates {

    private record State(Instant lastOpenedAt, Instant lastEventAt) {
    }

    private final Map<String, State> gates = new ConcurrentHashMap<>();

    /** Cổng vừa mở: đặt cả lần mở cuối lẫn {@code lastEventAt}. */
    public void markOpened(String gateId, Instant at) {
        gates.compute(gateId, (id, s) -> new State(at, at));
    }

    /** Sự kiện không mở cổng (từ chối): chỉ cập nhật {@code lastEventAt}. */
    public void markEvent(String gateId, Instant at) {
        gates.compute(gateId, (id, s) -> new State(s == null ? null : s.lastOpenedAt(), at));
    }

    public GateStatus status(String gateId, boolean alwaysFails, Duration openDuration, Instant now) {
        State s = gates.get(gateId);
        Instant lastEventAt = s == null ? null : s.lastEventAt();
        if (alwaysFails) {
            return new GateStatus(gateId, "OFFLINE", lastEventAt);
        }
        if (s != null && s.lastOpenedAt() != null
                && Duration.between(s.lastOpenedAt(), now).compareTo(openDuration) < 0) {
            return new GateStatus(gateId, "OPEN", lastEventAt);
        }
        return new GateStatus(gateId, "CLOSED", lastEventAt);
    }
}
