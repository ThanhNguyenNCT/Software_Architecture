package vn.edu.hcmut.tmc.qr;

import java.util.Optional;

import vn.edu.hcmut.tmc.qr.domain.PublicKeyRecord;

/** Port đọc public key của khóa ký hiện tại từ sổ gốc core. */
public interface SigningKeyCatalog {

    Optional<PublicKeyRecord> find(int keyVersion);
}
