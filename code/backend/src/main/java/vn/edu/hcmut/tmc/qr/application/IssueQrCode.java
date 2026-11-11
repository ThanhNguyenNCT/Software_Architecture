package vn.edu.hcmut.tmc.qr.application;

import java.time.Clock;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.qr.domain.QrSigner;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Use case: cấp mã QR động đã ký cho nhân viên đang đăng nhập (vai core). */
@Service
@Profile(Profiles.CORE)
public class IssueQrCode {

    private final QrSigner signer;
    private final Clock clock;

    public IssueQrCode(QrSigner signer, Clock clock) {
        this.signer = signer;
        this.clock = clock;
    }

    public IssuedQrCode issue(long employeeId) {
        // T42: kiểm tra employee ACTIVE, timeStep = TimeStep.of(clock.instant()), nonce 8 byte ngẫu nhiên,
        // payload = QrPayload(...), code = "v1." + b64u(payload) + "." + b64u(signer.sign(...)).
        throw new UnsupportedOperationException("T42");
    }
}
