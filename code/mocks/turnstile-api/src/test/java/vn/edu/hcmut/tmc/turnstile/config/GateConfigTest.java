package vn.edu.hcmut.tmc.turnstile.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class GateConfigTest {

    @Test
    void rejectsOutOfRange() {
        assertThatThrownBy(() -> new GateConfig(10001, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GateConfig(-1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GateConfig(0, 1.5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GateConfig(0, -0.1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void alwaysFailsOnlyAtRateOne() {
        assertThat(new GateConfig(0, 1).alwaysFails()).isTrue();
        assertThat(new GateConfig(0, 0.99).alwaysFails()).isFalse();
    }
}
