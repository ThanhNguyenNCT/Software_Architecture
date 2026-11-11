package vn.edu.hcmut.tmc.qr.infrastructure;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một dòng core.signing_key: chỉ public key + metadata. Khóa riêng không bao giờ vào DB. */
@Entity
@Table(schema = "core", name = "signing_key")
class SigningKeyEntity {

    @Id
    @Column(name = "key_version")
    private Integer keyVersion;

    @Column(nullable = false, length = 16)
    private String alg;

    @Column(name = "public_key", nullable = false)
    private byte[] publicKey;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "not_before", nullable = false)
    private Instant notBefore;

    @Column(name = "not_after")
    private Instant notAfter;

    protected SigningKeyEntity() {
    }

    Integer getKeyVersion() {
        return keyVersion;
    }

    String getAlg() {
        return alg;
    }

    byte[] getPublicKey() {
        return publicKey.clone();
    }

    String getStatus() {
        return status;
    }

    Instant getNotBefore() {
        return notBefore;
    }

    Instant getNotAfter() {
        return notAfter;
    }
}
