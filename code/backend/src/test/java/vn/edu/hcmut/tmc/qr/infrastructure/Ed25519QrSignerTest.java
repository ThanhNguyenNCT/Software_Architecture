package vn.edu.hcmut.tmc.qr.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.Signature;

import org.junit.jupiter.api.Test;

import vn.edu.hcmut.tmc.support.QrTestKeys;

class Ed25519QrSignerTest {

    @Test
    void signsInputWithConfiguredPkcs8Key() throws Exception {
        Ed25519QrSigner signer = new Ed25519QrSigner(new QrProperties(QrTestKeys.privateKeyPath(), 3));
        byte[] input = "v1.test-payload".getBytes(StandardCharsets.US_ASCII);

        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(QrTestKeys.publicKey());
        verifier.update(input);

        assertThat(signer.currentKeyVersion()).isEqualTo(3);
        assertThat(verifier.verify(signer.sign(input))).isTrue();
    }

    @Test
    void reportsMissingPrivateKeyConfiguration() {
        Ed25519QrSigner signer = new Ed25519QrSigner(new QrProperties("", 1));

        assertThatThrownBy(() -> signer.sign(new byte[] {1}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TMC_QR_PRIVATE_KEY_PATH");
    }
}
