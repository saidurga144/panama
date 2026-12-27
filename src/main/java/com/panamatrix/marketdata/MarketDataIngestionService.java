package com.panamatrix.marketdata;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Single-threaded ingestion into a caller-owned, reusable buffer. */
public final class MarketDataIngestionService {
    public void ingestBatch(MockMarketDataGenerator generator, MarketDataBuffer buffer, int count) {
        if (count < 0 || count > buffer.remaining()) throw new IllegalArgumentException("Batch exceeds remaining capacity");
        for (int i = 0; i < count; i++) generator.writeNext(buffer);
    }

    /** Delivers each full batch synchronously. The buffer is cleared after the callback. */
    public void ingestContinuously(MockMarketDataGenerator generator, MarketDataBuffer buffer, int batchSize,
                                   BooleanSupplier stop, Consumer<MarketDataBuffer> consumer) throws InterruptedException {
        if (batchSize <= 0 || batchSize > buffer.capacity() || buffer.size() != 0)
            throw new IllegalArgumentException("Continuous ingestion requires an empty buffer and valid batch size");
        try {
            while (!stop.getAsBoolean()) {
                while (buffer.size() < batchSize && !stop.getAsBoolean()) generator.writeNextPaced(buffer);
                if (buffer.size() > 0) consumer.accept(buffer);
                buffer.clear();
            }
        } finally {
            buffer.clear();
        }
    }
}
