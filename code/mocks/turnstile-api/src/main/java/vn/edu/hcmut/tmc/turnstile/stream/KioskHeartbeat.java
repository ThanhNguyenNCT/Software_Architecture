package vn.edu.hcmut.tmc.turnstile.stream;

import java.time.Instant;

/** SSE {@code kiosk-heartbeat} ({@code KioskHeartbeatEvent}); {@code lastSyncAt} null nếu kiosk chưa từng đồng bộ. */
public record KioskHeartbeat(String kioskId, boolean online, long outboxSize, Instant lastSyncAt, Instant at)
        implements GateEvent {
}
