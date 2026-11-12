package vn.edu.hcmut.tmc.qr.domain;

import java.util.Optional;

/**
 * Port tra public key theo {@code keyVersion} (DIP). Ở edge là bản sao {@code edge.public_key}; trong test
 * là keyset của file vector.
 */
public interface KeySet {

    Optional<PublicKeyRecord> find(int keyVersion);
}
