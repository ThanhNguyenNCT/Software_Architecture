package vn.edu.hcmut.tmc.qr.infrastructure;

import java.sql.Timestamp;
import java.util.Base64;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigApplier;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Phía edge: thay toàn bộ edge.public_key bằng danh sách key trong ảnh chụp. {@code GET /api/kiosk/keys}
 * (T42) đọc bảng này, không đọc core.signing_key.
 */
@Component
@Profile(Profiles.EDGE)
class PublicKeyReplica implements EdgeConfigApplier {

    private static final Base64.Decoder B64URL = Base64.getUrlDecoder();

    private final JdbcClient jdbc;

    PublicKeyReplica(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void apply(EdgeConfigSnapshot snapshot) {
        jdbc.sql("DELETE FROM edge.public_key").update();
        for (EdgeConfigSnapshot.PublicKeyEntry key : snapshot.keys()) {
            jdbc.sql("""
                    INSERT INTO edge.public_key (key_version, alg, public_key, status, not_before, not_after)
                    VALUES (:v, :alg, :pk, :status, :nb, :na)
                    """)
                    .param("v", key.keyVersion())
                    .param("alg", key.alg())
                    .param("pk", B64URL.decode(key.publicKey()))
                    .param("status", key.status())
                    .param("nb", Timestamp.from(key.notBefore()))
                    .param("na", Timestamp.from(key.notAfter()))
                    .update();
        }
    }
}
