package vn.edu.hcmut.tmc.turnstile.stream;

import java.time.Instant;
import java.util.UUID;

/** SSE {@code gate-unavailable} ({@code GateUnavailableEvent}): mock vừa trả 503 cho {@code open}. */
public record GateUnavailable(String gateId, UUID eventId, long latencyMs, Instant at) implements GateEvent {
}
