package vn.edu.hcmut.tmc.turnstile.kiosk;

import java.time.Clock;
import java.util.Set;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import vn.edu.hcmut.tmc.turnstile.shared.StrictJson;
import vn.edu.hcmut.tmc.turnstile.stream.GateEventSink;
import vn.edu.hcmut.tmc.turnstile.stream.KioskHeartbeat;

/**
 * {@code POST /gates/kiosks/{kioskId}/heartbeat}: kiosk gửi mỗi 5 s. Mock không lưu, chỉ phát SSE
 * {@code kiosk-heartbeat} để panel dựng bảng kiosk (spec mục 6.4).
 */
@RestController
public class HeartbeatController {

    private static final Set<String> FIELDS = Set.of("online", "outboxSize", "lastSyncAt");

    private final GateEventSink sink;
    private final Clock clock;

    public HeartbeatController(GateEventSink sink, Clock clock) {
        this.sink = sink;
        this.clock = clock;
    }

    @PostMapping("/gates/kiosks/{kioskId}/heartbeat")
    public ResponseEntity<Void> heartbeat(@PathVariable String kioskId, @RequestBody JsonNode body) {
        String kiosk = StrictJson.pathId(kioskId, "kioskId");
        JsonNode obj = StrictJson.object(body, FIELDS);
        var event = new KioskHeartbeat(kiosk,
                StrictJson.bool(obj, "online"),
                StrictJson.integer(obj, "outboxSize", 0, Long.MAX_VALUE),
                StrictJson.nullableInstant(obj, "lastSyncAt").orElse(null),
                clock.instant());
        sink.publish(event);
        return ResponseEntity.noContent().build();
    }
}
