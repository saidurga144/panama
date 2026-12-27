package com.panamatrix.marketdata;

import java.nio.BufferOverflowException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MarketDataTest {
    @Test void deterministicGeneratorAndOffHeapReaderAgree() {
        var objects = new MockMarketDataGenerator(42, 1000, 1000);
        var direct = new MockMarketDataGenerator(42, 1000, 1000);
        var buffer = new MarketDataBuffer(20);
        try (buffer) {
            new MarketDataIngestionService().ingestBatch(direct, buffer, 20);
            var reader = buffer.reader();
            for (int i = 0; i < 20; i++) {
                var tick = objects.nextTick();
                assertTrue(reader.next());
                assertEquals(tick.symbolId(), reader.symbolId());
                assertEquals(tick.price(), reader.price());
                assertEquals(tick.volume(), reader.volume());
                assertEquals(tick.timestamp(), reader.timestamp());
                assertEquals(tick.bid(), reader.bid());
                assertEquals(tick.ask(), reader.ask());
            }
            assertFalse(reader.next());
            assertThrows(IllegalStateException.class, reader::price);
            assertEquals(1.0, buffer.utilization());
            assertThrows(BufferOverflowException.class, () -> direct.writeNext(buffer));
            assertThrows(IllegalArgumentException.class, () ->
                    new MarketDataIngestionService().ingestBatch(direct, buffer, 1));
            buffer.clear();
            assertEquals(0, buffer.size());
            assertThrows(IllegalArgumentException.class, () -> buffer.append(0, -1, 1, 1, 1, 2));
        }
        assertFalse(buffer.isAlive());
    }

    @Test void rejectsInvalidCapacityAndTicks() {
        assertThrows(IllegalArgumentException.class, () -> new MarketDataBuffer(0));
        assertThrows(ArithmeticException.class, () -> new MarketDataBuffer(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> new MarketTick(0, 10, 1, 0, 12, 11));
        assertThrows(IllegalArgumentException.class, () -> new MockMarketDataGenerator(1, 0, 0));
    }

    @Test void continuousDeliveryReusesAndClearsBuffer() throws Exception {
        try (var buffer = new MarketDataBuffer(2)) {
            var batches = new java.util.concurrent.atomic.AtomicInteger();
            new MarketDataIngestionService().ingestContinuously(new MockMarketDataGenerator(1, 0, 1_000_000),
                    buffer, 2, () -> batches.get() == 2, batch -> {
                        assertSame(buffer, batch);
                        assertEquals(2, batch.size());
                        batches.incrementAndGet();
                    });
            assertEquals(2, batches.get());
            assertEquals(0, buffer.size());
        }
    }
}
