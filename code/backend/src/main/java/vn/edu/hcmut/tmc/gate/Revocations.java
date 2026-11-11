package vn.edu.hcmut.tmc.gate;

import java.util.List;

/** Body của {@code GET /api/kiosk/revocations}. */
public record Revocations(long version, List<Long> revokedEmployeeIds, List<Integer> revokedKeyVersions) {
}
