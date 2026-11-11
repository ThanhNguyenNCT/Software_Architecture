package vn.edu.hcmut.tmc.gate;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.shared.Profiles;

/** Danh sách nhân viên và phiên bản khóa bị thu hồi, kiosk tải về để từ chối khi offline. */
@Service
@Profile(Profiles.EDGE)
class RevocationService {

    Revocations current() {
        throw new UnsupportedOperationException("T43");
    }
}
