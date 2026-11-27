package vn.edu.hcmut.tmc.qr.infrastructure;

import java.sql.Timestamp;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.qr.SigningKeyCatalog;
import vn.edu.hcmut.tmc.qr.domain.PublicKeyRecord;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Core tra khóa ký hiện hành từ sổ gốc; không dùng bản sao edge để cấp mã. */
@Component
@Profile(Profiles.CORE)
class CoreSigningKeyCatalog implements SigningKeyCatalog {

    private final JdbcClient jdbc;

    CoreSigningKeyCatalog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PublicKeyRecord> find(int keyVersion) {
        return jdbc.sql("""
                SELECT key_version, public_key, status, not_before, not_after
                FROM core.signing_key WHERE key_version = :version
                """)
                .param("version", keyVersion)
                .query((rs, row) -> new PublicKeyRecord(
                        rs.getInt("key_version"),
                        rs.getBytes("public_key"),
                        rs.getString("status"),
                        rs.getObject("not_before", Timestamp.class).toInstant(),
                        rs.getObject("not_after", Timestamp.class).toInstant()))
                .optional();
    }
}
