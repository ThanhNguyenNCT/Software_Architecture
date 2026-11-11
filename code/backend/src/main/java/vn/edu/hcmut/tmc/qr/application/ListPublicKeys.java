package vn.edu.hcmut.tmc.qr.application;

import java.util.List;

import org.springframework.stereotype.Service;

/** Use case: liệt kê public key (ACTIVE/RETIRED/REVOKED) cho {@code GET /api/kiosk/keys}. */
@Service
public class ListPublicKeys {

    public List<PublicKeyView> list() {
        throw new UnsupportedOperationException("T42");
    }
}
