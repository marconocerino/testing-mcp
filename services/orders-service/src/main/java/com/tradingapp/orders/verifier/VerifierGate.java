package com.tradingapp.orders.verifier;

import com.tradingapp.orders.api.ApiException;
import com.tradingapp.orders.api.ErrorCode;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * How the service uses the {@link Verifier}: a pre-action check that fails closed (deny, timeout
 * or error all stop the action), and recording that never blocks a completed action.
 */
@Component
public class VerifierGate {

    private static final Logger log = LoggerFactory.getLogger(VerifierGate.class);

    private final Verifier verifier;
    private final Duration timeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public VerifierGate(Verifier verifier, @Value("${verifier.check-timeout:2s}") Duration timeout) {
        this.verifier = verifier;
        this.timeout = timeout;
    }

    /** Returns only if the verifier allowed the action; otherwise throws and the action must not run. */
    public void requireAllowed(Verifier.Check check) {
        Future<Verifier.Decision> answer = executor.submit(() -> verifier.check(check));
        Verifier.Decision decision;
        try {
            decision = answer.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            answer.cancel(true);
            throw unavailable(check, "timed out");
        } catch (ExecutionException e) {
            throw unavailable(check, "failed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(check, "was interrupted");
        }
        if (decision == null || !decision.allowed()) {
            List<String> reasons = decision == null ? List.of() : decision.reasons();
            throw new ApiException(
                    ErrorCode.VERIFIER_DENIED,
                    "The verifier did not allow '" + check.action() + "'"
                            + (reasons.isEmpty() ? "." : ": " + String.join("; ", reasons)));
        }
    }

    /** Records a completed step. A failure is logged, not thrown: the step already happened. */
    public String record(Verifier.Block block) {
        try {
            return verifier.record(block);
        } catch (RuntimeException e) {
            log.warn("verifier block for '{}' (request {}) was not recorded", block.action(), block.requestId(), e);
            return null;
        }
    }

    private static ApiException unavailable(Verifier.Check check, String what) {
        log.warn("verifier check for '{}' (request {}) {}; not proceeding", check.action(), check.requestId(), what);
        return new ApiException(
                ErrorCode.VERIFIER_UNAVAILABLE,
                "The safety check for '" + check.action() + "' " + what + ". Nothing was done; try again.");
    }
}
