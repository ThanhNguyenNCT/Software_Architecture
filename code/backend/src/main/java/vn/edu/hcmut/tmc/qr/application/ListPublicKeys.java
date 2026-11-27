package vn.edu.hcmut.tmc.qr.application;

import java.util.List;
import java.sql.Timestamp;
import java.util.Base64;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.shared.Profiles;

/** Use case: liệt kê public key (ACTIVE/RETIRED/REVOKED) cho {@code GET /api/kiosk/keys}. */
@Service
@Profile(Profiles.EDGE)
public class ListPublicKeys {

    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();

    private final JdbcClient jdbc;

    public ListPublicKeys(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<PublicKeyView> list() {
        return jdbc.sql("""
                SELECT key_version, alg, public_key, not_before, not_after, status
                FROM edge.public_key ORDER BY key_version
                """)
                .query((rs, row) -> new PublicKeyView(
                        rs.getInt("key_version"),
                        rs.getString("alg"),
                        B64URL.encodeToString(rs.getBytes("public_key")),
                        rs.getObject("not_before", Timestamp.class).toInstant(),
                        rs.getObject("not_after", Timestamp.class).toInstant(),
                        rs.getString("status")))
                .list();
    }
}
