package vn.edu.hcmut.tmc.turnstile.stream;

import java.time.Instant;
import java.util.UUID;

/** SSE {@code gate-rejected} ({@code GateRejectedEvent}); {@code eventId} có thể null (QR không đọc được). */
public record GateRejected(String gateId, UUID eventId, String reason, Instant at) implements GateEvent {
}
