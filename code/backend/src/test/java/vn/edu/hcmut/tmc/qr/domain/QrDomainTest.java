package vn.edu.hcmut.tmc.qr.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** Kiểm đầu vào của payload, codec và khóa: giá trị ngoài khoảng của định dạng QR v1 bị chặn sớm. */
class QrDomainTest {

    private static final byte[] NONCE = new byte[8];

    @Test
    void payloadRejectsValuesOutsideWireFormat() {
        assertThatThrownBy(() -> new QrPayload(-1, 1, 1, NONCE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QrPayload(0x1_0000_0000L, 1, 1, NONCE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QrPayload(1, -1, 1, NONCE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QrPayload(1, 1, 0x1_0000, NONCE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QrPayload(1, 1, 1, new byte[7])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QrPayload(1, 1, 1, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void payloadCopiesNonceDefensively() {
        byte[] nonce = {1, 2, 3, 4, 5, 6, 7, 8};
        QrPayload p = new QrPayload(1, 1, 1, nonce);
        nonce[0] = 9;
        p.nonce()[1] = 9;
        assertThat(p.nonce()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
    }

    @Test
    void maxU32AndU16RoundTrip() {
        QrPayload p = new QrPayload(0xFFFF_FFFFL, 0xFFFF_FFFFL, 0xFFFF, NONCE);
        String code = QrCodec.encode(p, new byte[QrCodec.SIGNATURE_LENGTH]);
        QrPayload back = QrCodec.decode(code).payload();
        assertThat(back.employeeId()).isEqualTo(0xFFFF_FFFFL);
        assertThat(back.timeStep()).isEqualTo(0xFFFF_FFFFL);
        assertThat(back.keyVersion()).isEqualTo(0xFFFF);
    }

    @Test
    void encodeRejectsWrongSignatureLength() {
        QrPayload p = new QrPayload(1, 1, 1, NONCE);
        assertThatThrownBy(() -> QrCodec.encode(p, new byte[63])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> QrCodec.encode(p, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void decodeRejectsLengthThatIsNotBase64() {
        // 25 ký tự base64url: độ dài % 4 == 1 không giải được
        assertThatThrownBy(() -> QrCodec.decode("v1.AAAAAAAAAAAAAAAAAAAAAAAAA." + "A".repeat(86)))
                .isInstanceOf(MalformedQrException.class);
    }

    @Test
    void keyRecordRejectsWrongLengthAndUnknownStatus() {
        Instant t = Instant.parse("2026-11-01T00:00:00Z");
        assertThatThrownBy(() -> new PublicKeyRecord(1, new byte[31], "ACTIVE", t, t.plusSeconds(60)))
                .isInstanceOf(IllegalArgumentException.class);
        PublicKeyRecord weird = new PublicKeyRecord(1, new byte[32], "PENDING", t, t.plusSeconds(3600));
        assertThat(weird.usableFor(TimeStep.of(t))).isFalse();
    }

    @Test
    void timeStepEndIsStartOfNextStep() {
        long step = TimeStep.of(Instant.parse("2026-11-11T01:00:10Z"));
        assertThat(TimeStep.end(step)).isEqualTo(Instant.parse("2026-11-11T01:00:30Z"));
    }

    /** Khóa 32 byte không phải điểm hợp lệ trên đường cong: coi như chữ ký sai, không ném lỗi ra ngoài. */
    @Test
    void invalidPublicKeyBytesGiveSignatureInvalid() {
        Instant nb = Instant.parse("2026-11-01T00:00:00Z");
        byte[] notAPoint = new byte[32];
        java.util.Arrays.fill(notAPoint, (byte) 0xFF);
        PublicKeyRecord key = new PublicKeyRecord(1, notAPoint, "ACTIVE", nb, nb.plusSeconds(86_400 * 365));
        long step = TimeStep.of(nb.plusSeconds(3600));
        String code = QrCodec.encode(new QrPayload(1, step, 1, NONCE), new byte[64]);
        QrVerifier.Result r = new QrVerifier(v -> Optional.of(key)).verify(code, step);
        assertThat(r.problem()).isEqualTo(QrVerifier.SIGNATURE_INVALID);
        assertThat(r.valid()).isFalse();
    }
}
