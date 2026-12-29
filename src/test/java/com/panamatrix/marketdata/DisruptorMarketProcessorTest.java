package com.panamatrix.marketdata;

import com.panamatrix.memory.OffHeapMarketBuffer;
import com.panamatrix.pricing.BlackScholesEngine;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class DisruptorMarketProcessorTest {
    private static final Duration WAIT = Duration.ofSeconds(5);
    private static MarketTick tick(long id) { return new MarketTick(0, 100, 10, id, 99, 101); }

    @Test void concurrentProducersDrainAndPriceInConsumerOwnedMemory() throws Exception {
        long before = OffHeapMarketBuffer.liveBytes();
        var ids = new HashSet<Long>();
        var processor = new DisruptorMarketProcessor(64, 16, DisruptorMarketProcessor.Stage.VECTOR, (ticks, prices) -> {
            assertTrue(ticks.isAlive());
            var reader = ticks.reader();
            int i = 0;
            while (reader.next()) {
                ids.add(reader.timestamp());
                assertEquals(BlackScholesEngine.price(reader.price(), 100, 1, .05, .2).callPrice(),
                        prices.prices.callPrice[i++], 1e-8);
            }
            assertEquals(i, prices.size());
        });
        try (processor; var producers = Executors.newFixedThreadPool(4)) {
            var tasks = new ArrayList<Future<?>>();
            for (int p = 0; p < 4; p++) {
                final int base = p * 250;
                tasks.add(producers.submit(() -> {
                    for (int i = 0; i < 250; i++) assertTrue(processor.publish(tick(base + i), WAIT));
                }));
            }
            for (var task : tasks) task.get(10, TimeUnit.SECONDS);
        }
        assertEquals(1000, ids.size());
        assertEquals(1000, processor.metrics().processed());
        assertEquals(0, processor.metrics().errors());
        assertEquals(before, OffHeapMarketBuffer.liveBytes());
        assertFalse(processor.publish(tick(1001), Duration.ZERO));
    }

    @Test void boundedRingRejectsWhenConsumerIsBlockedAndRecovers() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var processor = new DisruptorMarketProcessor(2, 1, DisruptorMarketProcessor.Stage.EVENTS, (t, p) -> {
            entered.countDown();
            try { assertTrue(release.await(5, TimeUnit.SECONDS)); }
            catch (InterruptedException e) { throw new IllegalStateException(e); }
        });
        try {
            assertTrue(processor.publish(tick(0), WAIT));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertTrue(processor.publish(tick(1), WAIT));
            assertFalse(processor.publish(tick(2), Duration.ZERO));
        } finally { release.countDown(); processor.close(); }
        assertEquals(2, processor.metrics().processed());
        assertTrue(processor.metrics().backpressureRetries() > 0);
        assertEquals(1, processor.metrics().rejected());
    }

    @Test void callbackFailureDoesNotStopLaterEvents() {
        var calls = new AtomicInteger();
        var processor = new DisruptorMarketProcessor(8, 1, DisruptorMarketProcessor.Stage.OFF_HEAP, (t, p) -> {
            if (calls.getAndIncrement() == 0) throw new IllegalStateException("test failure");
        });
        try (processor) {
            assertTrue(processor.publish(tick(0), WAIT));
            assertTrue(processor.publish(tick(1), WAIT));
        }
        assertEquals(1, processor.metrics().errors());
        assertEquals(1, processor.metrics().processed());
    }

    @Test void validatesCapacityAndInputBeforeClaiming() {
        assertThrows(IllegalArgumentException.class, () -> new DisruptorMarketProcessor(3, 1,
                DisruptorMarketProcessor.Stage.EVENTS, (t, p) -> {}));
        try (var processor = new DisruptorMarketProcessor(8, 4, DisruptorMarketProcessor.Stage.EVENTS, (t, p) -> {})) {
            assertThrows(IllegalArgumentException.class, () -> processor.publish(0, -1, 1, 0, 1, 2, WAIT));
            assertTrue(processor.publish(tick(0), WAIT));
        }
    }
}
