package vn.edu.hcmut.tmc.qr.infrastructure;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.qr.KeyDirectory;
import vn.edu.hcmut.tmc.qr.domain.KeySet;
import vn.edu.hcmut.tmc.qr.domain.PublicKeyRecord;
import vn.edu.hcmut.tmc.shared.Profiles;

/**
 * Adapter edge: tra khóa trong bản sao {@code edge.public_key} (do {@link PublicKeyReplica} ghi từ ảnh chụp
 * của core). Đọc DB mỗi lần: bảng nhỏ (vài dòng), tra theo khóa chính.
 */
@Component
@Profile(Profiles.EDGE)
class EdgePublicKeySet implements KeySet, KeyDirectory {

    private final JdbcClient jdbc;

    EdgePublicKeySet(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PublicKeyRecord> find(int keyVersion) {
        return jdbc.sql("""
                SELECT key_version, public_key, status, not_before, not_after
                FROM edge.public_key WHERE key_version = :v AND alg = 'Ed25519'
                """)
                .param("v", keyVersion)
                .query((rs, n) -> new PublicKeyRecord(
                        rs.getInt("key_version"),
                        rs.getBytes("public_key"),
                        rs.getString("status"),
                        rs.getObject("not_before", Timestamp.class).toInstant(),
                        rs.getObject("not_after", Timestamp.class).toInstant()))
                .optional();
    }

    @Override
    public List<Integer> revokedKeyVersions() {
        return jdbc.sql("SELECT key_version FROM edge.public_key WHERE status = 'REVOKED' ORDER BY key_version")
                .query(Integer.class)
                .list();
    }
}
