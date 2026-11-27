package vn.edu.hcmut.tmc.turnstile.stream;

import java.time.Instant;
import java.util.UUID;

/** SSE {@code gate-opened} ({@code GateOpenedEvent}). */
public record GateOpened(String gateId, UUID eventId, long employeeId, String direction, long latencyMs, Instant at)
        implements GateEvent {
}
