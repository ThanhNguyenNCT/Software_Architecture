package vn.edu.hcmut.tmc.turnstile.gate;

import java.util.Set;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import vn.edu.hcmut.tmc.turnstile.shared.StrictJson;

/** {@code /gates/{gateId}/open|reject|status} theo docs/api/turnstile-mock.yaml. */
@RestController
public class GateController {

    private static final Set<String> OPEN_FIELDS = Set.of("eventId", "employeeId", "direction");
    private static final Set<String> REJECT_FIELDS = Set.of("eventId", "reason");
    private static final Set<String> DIRECTIONS = Set.of("IN", "OUT");

    private final GateService service;

    public GateController(GateService service) {
        this.service = service;
    }

    @PostMapping("/gates/{gateId}/open")
    public ResponseEntity<OpenResult> open(@PathVariable String gateId, @RequestBody JsonNode body) {
        String gate = StrictJson.pathId(gateId, "gateId");
        JsonNode obj = StrictJson.object(body, OPEN_FIELDS);
        var cmd = new OpenCommand(gate,
                StrictJson.uuid(obj, "eventId"),
                StrictJson.integer(obj, "employeeId", 1, Long.MAX_VALUE),
                StrictJson.oneOf(obj, "direction", DIRECTIONS));
        return ResponseEntity.ok(service.open(cmd));
    }

    @PostMapping("/gates/{gateId}/reject")
    public ResponseEntity<Void> reject(@PathVariable String gateId, @RequestBody JsonNode body) {
        String gate = StrictJson.pathId(gateId, "gateId");
        JsonNode obj = StrictJson.object(body, REJECT_FIELDS);
        var eventId = StrictJson.optionalUuid(obj, "eventId");
        String reason = StrictJson.text(obj, "reason", StrictJson.REASON);
        service.reject(gate, eventId.orElse(null), reason);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/gates/{gateId}/status")
    public GateStatus status(@PathVariable String gateId) {
        return service.status(StrictJson.pathId(gateId, "gateId"));
    }
}
