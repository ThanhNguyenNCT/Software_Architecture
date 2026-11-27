package vn.edu.hcmut.tmc.qr.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import vn.edu.hcmut.tmc.identity.Employee;
import vn.edu.hcmut.tmc.identity.EmployeeRepository;
import vn.edu.hcmut.tmc.qr.SigningKeyCatalog;
import vn.edu.hcmut.tmc.qr.domain.PublicKeyRecord;
import vn.edu.hcmut.tmc.qr.domain.QrCodec;
import vn.edu.hcmut.tmc.qr.domain.QrSigner;
import vn.edu.hcmut.tmc.qr.domain.TimeStep;
import vn.edu.hcmut.tmc.shared.problem.ProblemException;

@ExtendWith(MockitoExtension.class)
class IssueQrCodeTest {

    private static final Instant NOW = Instant.parse("2026-11-21T00:00:07Z");

    @Mock
    EmployeeRepository employees;

    @Mock
    SigningKeyCatalog signingKeys;

    @Mock
    QrSigner signer;

    IssueQrCode issueQrCode;
    Employee employee;

    @BeforeEach
    void setUp() {
        issueQrCode = new IssueQrCode(signer, Clock.fixed(NOW, ZoneOffset.UTC), employees, signingKeys);
        employee = org.mockito.Mockito.mock(Employee.class);
        lenient().when(employee.getId()).thenReturn(100042L);
        lenient().when(employee.getStatus()).thenReturn(Employee.Status.ACTIVE);
        lenient().when(employees.findById(100042L)).thenReturn(Optional.of(employee));
        lenient().when(signer.currentKeyVersion()).thenReturn(3);
        lenient().when(signingKeys.find(3)).thenReturn(Optional.of(new PublicKeyRecord(
                3, new byte[PublicKeyRecord.RAW_KEY_LENGTH], "ACTIVE",
                NOW.minusSeconds(30), NOW.plusSeconds(30))));
        lenient().when(signer.sign(any())).thenReturn(new byte[QrCodec.SIGNATURE_LENGTH]);
    }

    @Test
    void issuesFreshCodeForActiveEmployeeAndCurrentKey() {
        IssuedQrCode first = issueQrCode.issue(100042L);
        IssuedQrCode second = issueQrCode.issue(100042L);

        var decoded = QrCodec.decode(first.code());
        assertThat(decoded.payload().employeeId()).isEqualTo(100042L);
        assertThat(decoded.payload().timeStep()).isEqualTo(TimeStep.of(NOW));
        assertThat(decoded.payload().keyVersion()).isEqualTo(3);
        assertThat(decoded.payload().nonce()).hasSize(8);
        assertThat(first.expiresAt()).isEqualTo(TimeStep.end(TimeStep.of(NOW)));
        assertThat(first.serverTime()).isEqualTo(NOW);
        assertThat(second.code()).isNotEqualTo(first.code());
    }

    @Test
    void refusesRevokedEmployee() {
        when(employee.getStatus()).thenReturn(Employee.Status.REVOKED);

        assertThatThrownBy(() -> issueQrCode.issue(100042L))
                .isInstanceOf(ProblemException.class)
                .extracting(ex -> ((ProblemException) ex).slug())
                .isEqualTo("employee-revoked");
        verify(signer, never()).sign(any());
    }

    @Test
    void refusesMissingOrInactiveSigningKey() {
        when(signingKeys.find(3)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> issueQrCode.issue(100042L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("keyVersion 3");
        verify(signer, never()).sign(any());
    }
}
