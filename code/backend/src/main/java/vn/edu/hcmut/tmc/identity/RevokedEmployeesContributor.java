package vn.edu.hcmut.tmc.identity;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import vn.edu.hcmut.tmc.edgesync.EdgeConfigContributor;
import vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Phía core: đưa nhân viên bị thu hồi vào ảnh chụp, để kiosk từ chối cả khi mất mạng. */
@Component
@Profile(Profiles.CORE)
class RevokedEmployeesContributor implements EdgeConfigContributor {

    private final JdbcClient jdbc;

    RevokedEmployeesContributor(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void contribute(EdgeConfigSnapshot.Builder snapshot) {
        jdbc.sql("SELECT id FROM core.employee WHERE status = 'REVOKED' ORDER BY id")
                .query(Long.class)
                .list()
                .forEach(snapshot::addRevokedEmployee);
    }
}
