package vn.edu.hcmut.tmc.turnstile.gate;

import java.util.UUID;

/** Một yêu cầu {@code POST /gates/{gateId}/open} đã qua validate. */
public record OpenCommand(String gateId, UUID eventId, long employeeId, String direction) {
}
