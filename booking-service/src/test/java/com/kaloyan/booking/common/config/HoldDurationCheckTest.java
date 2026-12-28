package com.kaloyan.booking.common.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HoldDurationCheckTest {

    private static final Duration TTL = Duration.ofMinutes(32);

    @Test
    void holdLongerThanSession_isAccepted() {
        assertThatCode(() -> new HoldDurationCheck(Duration.ofMinutes(37), TTL)).doesNotThrowAnyException();
    }

    @Test
    void holdNotLongerThanSession_isRejected() {
        assertThatThrownBy(() -> new HoldDurationCheck(TTL, TTL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("booking.hold-duration");
    }

    @Test
    void noSession_isNotChecked() {
        assertThatCode(() -> new HoldDurationCheck(Duration.ofMinutes(5), Duration.ZERO)).doesNotThrowAnyException();
    }
}
