package com.tradingapp.orders.support;

import com.tradingapp.orders.verifier.Verifier;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** A clock tests can move and a verifier tests can script. */
@TestConfiguration
public class TestSupport {

    /** Friday 2026-11-27 10:00 in New York: the market is open. */
    public static final Instant MARKET_OPEN = Instant.parse("2026-11-27T15:00:00Z");

    /** Saturday: the market is closed. */
    public static final Instant WEEKEND = Instant.parse("2026-11-28T15:00:00Z");

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock(MARKET_OPEN);
    }

    @Bean
    @Primary
    ScriptedVerifier scriptedVerifier() {
        return new ScriptedVerifier();
    }

    public static class MutableClock extends Clock {
        private volatile Instant now;

        public MutableClock(Instant now) {
            this.now = now;
        }

        public void set(Instant instant) {
            now = instant;
        }

        public void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    public static class ScriptedVerifier implements Verifier {
        public enum Mode {
            ALLOW,
            DENY,
            HANG,
            FAIL
        }

        public volatile Mode mode = Mode.ALLOW;
        public final List<Check> checks = new CopyOnWriteArrayList<>();
        public final List<Block> blocks = new CopyOnWriteArrayList<>();

        public void reset() {
            mode = Mode.ALLOW;
            checks.clear();
            blocks.clear();
        }

        @Override
        public Decision check(Check check) {
            checks.add(check);
            return switch (mode) {
                case ALLOW -> new Decision(true, List.of());
                case DENY -> new Decision(false, List.of("policy: two approvers needed"));
                case HANG -> {
                    try {
                        Thread.sleep(10_000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    yield new Decision(true, List.of());
                }
                case FAIL -> throw new IllegalStateException("validator unreachable");
            };
        }

        @Override
        public String record(Block block) {
            blocks.add(block);
            return "block-" + blocks.size();
        }
    }
}
