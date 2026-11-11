package vn.edu.hcmut.tmc.gate;

import java.time.Instant;

/** Response 201 của scan-claims. */
public record ScanClaim(String kioskId, String gateId, Instant claimedAt) {
}
