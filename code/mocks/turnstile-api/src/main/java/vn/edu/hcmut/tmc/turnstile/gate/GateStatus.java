package vn.edu.hcmut.tmc.turnstile.gate;

import java.time.Instant;

/**
 * Body của {@code GET /gates/{gateId}/status} ({@code GateStatus} trong hợp đồng).
 *
 * @param state       {@code OPEN}, {@code CLOSED} hoặc {@code OFFLINE}
 * @param lastEventAt null nếu cổng chưa từng có sự kiện
 */
public record GateStatus(String gateId, String state, Instant lastEventAt) {
}
