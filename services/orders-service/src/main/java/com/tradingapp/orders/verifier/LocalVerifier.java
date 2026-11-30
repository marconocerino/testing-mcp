package com.tradingapp.orders.verifier;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stand-in until the verifier SDK is linked: allows every check and logs blocks (digests only).
 * Selected with {@code verifier.mode=local}, the default. It must not be used outside local and
 * development environments: it stops nothing.
 */
@Component
@ConditionalOnProperty(name = "verifier.mode", havingValue = "local", matchIfMissing = true)
public class LocalVerifier implements Verifier {

    private static final Logger log = LoggerFactory.getLogger(LocalVerifier.class);

    @Override
    public Decision check(Check check) {
        log.info("verifier check (local, allow) action={} request={}", check.action(), check.requestId());
        return new Decision(true, List.of());
    }

    @Override
    public String record(Block block) {
        String id = Digests.of(block);
        log.info(
                "verifier block (local) id={} action={} request={} input={} output={} refs={}",
                id,
                block.action(),
                block.requestId(),
                block.inputDigest(),
                block.outputDigest(),
                block.references());
        return id;
    }
}
