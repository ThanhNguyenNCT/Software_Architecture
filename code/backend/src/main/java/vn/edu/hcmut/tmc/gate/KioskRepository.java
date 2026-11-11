package vn.edu.hcmut.tmc.gate;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Sổ kiosk (edge.kiosk). Chỉ lưu SHA-256 của API key, không lưu key gốc. */
@Repository
class KioskRepository {

    record KioskRow(String id, String gateId, String status) {

        boolean revoked() {
            return "REVOKED".equals(status);
        }
    }

    private final JdbcClient jdbc;

    KioskRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<KioskRow> findByApiKeyHash(String apiKeyHash) {
        return jdbc.sql("SELECT id, gate_id, status FROM edge.kiosk WHERE api_key_hash = :hash")
                .param("hash", apiKeyHash)
                .query(KioskRow.class)
                .optional();
    }
}
