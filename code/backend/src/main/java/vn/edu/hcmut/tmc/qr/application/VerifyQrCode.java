package vn.edu.hcmut.tmc.qr.application;

import java.time.Clock;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.qr.QrCheck;
import vn.edu.hcmut.tmc.qr.QrCodeVerifier;
import vn.edu.hcmut.tmc.qr.domain.KeySet;
import vn.edu.hcmut.tmc.qr.domain.QrCodec;
import vn.edu.hcmut.tmc.qr.domain.QrPayload;
import vn.edu.hcmut.tmc.qr.domain.QrVerifier;
import vn.edu.hcmut.tmc.qr.domain.TimeStep;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Use case (edge): xác minh mã bằng bản sao public key của edge và đồng hồ edge. */
@Service
@Profile(Profiles.EDGE)
class VerifyQrCode implements QrCodeVerifier {

    private final QrVerifier verifier;
    private final Clock clock;

    VerifyQrCode(KeySet keys, Clock clock) {
        this.verifier = new QrVerifier(keys);
        this.clock = clock;
    }

    @Override
    public QrCheck verify(String code) {
        QrVerifier.Result result = verifier.verify(code, TimeStep.of(clock.instant()));
        QrPayload p = result.payload();
        if (p == null) {
            return new QrCheck(result.problem(), null, null, null, null);
        }
        return new QrCheck(result.problem(), p.employeeId(), p.timeStep(), p.keyVersion(),
                QrCodec.nonceToString(p.nonce()));
    }
}
