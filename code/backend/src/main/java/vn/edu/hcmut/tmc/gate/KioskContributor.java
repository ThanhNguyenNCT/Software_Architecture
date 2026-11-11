package vn.edu.hcmut.tmc.gate;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigContributor;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Phía core: đưa sổ kiosk gốc (core.kiosk, chỉ hash của API key) vào ảnh chụp. */
@Component
@Profile(Profiles.CORE)
class KioskContributor implements EdgeConfigContributor {

    private final JdbcClient jdbc;

    KioskContributor(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void contribute(EdgeConfigSnapshot.Builder snapshot) {
        jdbc.sql("SELECT id, gate_id, api_key_hash, status FROM core.kiosk ORDER BY id")
                .query(EdgeConfigSnapshot.KioskEntry.class)
                .list()
                .forEach(snapshot::addKiosk);
    }
}
