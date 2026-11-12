package vn.edu.hcmut.tmc.qr;

import java.util.List;

/** API công khai của module qr ở edge: phiên bản khóa đã thu hồi, cho {@code GET /api/kiosk/revocations}. */
public interface KeyDirectory {

    /** Các {@code keyVersion} có status REVOKED trong bản sao edge.public_key, tăng dần. */
    List<Integer> revokedKeyVersions();
}
