package vn.edu.hcmut.tmc.qr.infrastructure;

import java.util.Base64;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigContributor;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Phía core: đưa mọi public key (kể cả RETIRED/REVOKED) vào ảnh chụp gửi edge. Khóa riêng không rời core. */
@Component
@Profile(Profiles.CORE)
class SigningKeyContributor implements EdgeConfigContributor {

    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();

    private final JdbcClient jdbc;

    SigningKeyContributor(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void contribute(EdgeConfigSnapshot.Builder snapshot) {
        jdbc.sql("""
                SELECT key_version, alg, public_key, status, not_before, not_after
                FROM core.signing_key ORDER BY key_version
                """)
                .query((rs, i) -> new EdgeConfigSnapshot.PublicKeyEntry(rs.getInt("key_version"), rs.getString("alg"),
                        B64URL.encodeToString(rs.getBytes("public_key")), rs.getString("status"),
                        rs.getTimestamp("not_before").toInstant(), rs.getTimestamp("not_after").toInstant()))
                .list()
                .forEach(snapshot::addKey);
    }
}
