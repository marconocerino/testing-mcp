package com.tradingapp.orders.verifier;

import java.util.List;

/**
 * The port to the internal verifier SDK (docs/verifier.md). v1 uses {@link LocalVerifier}; the SDK
 * adapter replaces it once the system is registered and its keys are in the secret manager.
 *
 * <p>Blocks and checks carry digests only: never balances, amounts, symbols or personal data.
 */
public interface Verifier {

    /** Pre-action check before a risky step. May block; {@link VerifierGate} enforces the timeout. */
    Decision check(Check check);

    /** Records a completed step; returns the block id to reference from later blocks. */
    String record(Block block);

    record Check(String action, String requestId, String actorDigest, String inputDigest, List<String> references) {}

    record Decision(boolean allowed, List<String> reasons) {}

    record Block(
            String action,
            String requestId,
            String actorDigest,
            String inputDigest,
            String outputDigest,
            List<String> references) {}
}
