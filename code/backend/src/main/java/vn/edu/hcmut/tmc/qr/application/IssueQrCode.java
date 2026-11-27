package vn.edu.hcmut.tmc.qr.application;

import java.time.Clock;
import java.time.Instant;
import java.security.SecureRandom;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import vn.edu.hcmut.tmc.identity.Employee;
import vn.edu.hcmut.tmc.identity.EmployeeRepository;
import vn.edu.hcmut.tmc.qr.SigningKeyCatalog;
import vn.edu.hcmut.tmc.qr.domain.PublicKeyRecord;
import vn.edu.hcmut.tmc.qr.domain.QrCodec;
import vn.edu.hcmut.tmc.qr.domain.QrPayload;
import vn.edu.hcmut.tmc.qr.domain.QrSigner;
import vn.edu.hcmut.tmc.qr.domain.TimeStep;
import vn.edu.hcmut.tmc.shared.problem.ProblemException;
import vn.edu.hcmut.tmc.shared.problem.ProblemTypes;
import vn.edu.hcmut.tmc.shared.Profiles;

/** Use case: cấp mã QR động đã ký cho nhân viên đang đăng nhập (vai core). */
@Service
@Profile(Profiles.CORE)
public class IssueQrCode {

    private final QrSigner signer;
    private final Clock clock;
    private final EmployeeRepository employees;
    private final SigningKeyCatalog signingKeys;
    private final SecureRandom secureRandom = new SecureRandom();

    public IssueQrCode(QrSigner signer, Clock clock, EmployeeRepository employees, SigningKeyCatalog signingKeys) {
        this.signer = signer;
        this.clock = clock;
        this.employees = employees;
        this.signingKeys = signingKeys;
    }

    public IssuedQrCode issue(long employeeId) {
        Employee employee = employees.findById(employeeId)
                .filter(found -> found.getStatus() == Employee.Status.ACTIVE)
                .orElseThrow(() -> new ProblemException(ProblemTypes.EMPLOYEE_REVOKED,
                        "Nhân viên đã bị thu hồi quyền."));

        Instant now = clock.instant();
        long timeStep = TimeStep.of(now);
        int keyVersion = signer.currentKeyVersion();
        PublicKeyRecord key = signingKeys.find(keyVersion)
                .filter(found -> "ACTIVE".equals(found.status()) && found.usableFor(timeStep))
                .orElseThrow(() -> new IllegalStateException(
                        "Không có public key ACTIVE hợp lệ cho keyVersion " + keyVersion + "."));

        byte[] nonce = new byte[QrPayload.NONCE_LENGTH];
        secureRandom.nextBytes(nonce);
        QrPayload payload = new QrPayload(employee.getId(), timeStep, key.keyVersion(), nonce);
        byte[] signature = signer.sign(QrCodec.signingInput(payload));
        String code = QrCodec.encode(payload, signature);
        return new IssuedQrCode(code, timeStep, TimeStep.end(timeStep), keyVersion, now);
    }
}
