package com.tradingapp.orders.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tradingapp.orders.api.ApiException;
import com.tradingapp.orders.api.ErrorCode;
import com.tradingapp.orders.support.TestSupport.ScriptedVerifier;
import com.tradingapp.orders.verifier.Verifier;
import com.tradingapp.orders.verifier.VerifierGate;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Risky actions fail closed: deny, timeout and errors all stop them (docs/verifier.md). */
class VerifierGateTest {

    private final ScriptedVerifier verifier = new ScriptedVerifier();
    private final VerifierGate gate = new VerifierGate(verifier, Duration.ofMillis(200));
    private final Verifier.Check check = new Verifier.Check("orders.place", "req-1", "sha256:a", "sha256:b", List.of());

    @Test
    void allowLetsTheActionRun() {
        assertThatCode(() -> gate.requireAllowed(check)).doesNotThrowAnyException();
    }

    @Test
    void denyStopsIt() {
        verifier.mode = ScriptedVerifier.Mode.DENY;
        assertThatThrownBy(() -> gate.requireAllowed(check))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VERIFIER_DENIED))
                .hasMessageContaining("two approvers");
    }

    @Test
    void aTimeoutStopsIt() {
        verifier.mode = ScriptedVerifier.Mode.HANG;
        long start = System.nanoTime();
        assertThatThrownBy(() -> gate.requireAllowed(check))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VERIFIER_UNAVAILABLE));
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void anErrorStopsIt() {
        verifier.mode = ScriptedVerifier.Mode.FAIL;
        assertThatThrownBy(() -> gate.requireAllowed(check))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VERIFIER_UNAVAILABLE));
    }

    @Test
    void aFailedRecordDoesNotUndoTheAction() {
        Verifier broken = new ScriptedVerifier() {
            @Override
            public String record(Block block) {
                throw new IllegalStateException("validator down");
            }
        };
        VerifierGate g = new VerifierGate(broken, Duration.ofMillis(200));
        assertThat(g.record(new Verifier.Block("orders.place", "r", "a", "b", "c", List.of())))
                .isNull();
    }
}
