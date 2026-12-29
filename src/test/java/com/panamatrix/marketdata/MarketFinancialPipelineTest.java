package com.panamatrix.marketdata;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MarketFinancialPipelineTest {
    @Test void ingestsAndPricesTheSameBatchInBothModes() {
        try (var ticks = new MarketDataBuffer(4097)) {
            new MarketDataIngestionService().ingestBatch(new MockMarketDataGenerator(42, 1000, 1000), ticks, 4097);
            var scalar = new FinancialResultsBuffer(4097);
            var vector = new FinancialResultsBuffer(4097);
            var pipeline = new MarketFinancialPipeline();
            pipeline.process(ticks, scalar, 100, 1, .05, .2, MarketFinancialPipeline.Mode.SCALAR);
            pipeline.process(ticks, vector, 100, 1, .05, .2, MarketFinancialPipeline.Mode.VECTOR);
            var floats = new FinancialResultsBuffer(4097);
            pipeline.process(ticks, floats, 100, 1, .05, .2, MarketFinancialPipeline.Mode.FLOAT_VECTOR);
            assertEquals(4097, vector.size());
            assertEquals(0, vector.rejected());
            assertTrue(vector.latencyNanos() > 0);
            for (int i = 0; i < vector.size(); i++) {
                assertEquals(scalar.symbolIds[i], vector.symbolIds[i]);
                assertEquals(scalar.timestamps[i], vector.timestamps[i]);
                assertEquals(scalar.prices.callPrice[i], vector.prices.callPrice[i], 1e-9);
                assertEquals(scalar.prices.putTheta[i], vector.prices.putTheta[i], 1e-9);
                assertEquals(scalar.prices.gamma[i], vector.prices.gamma[i], 1e-12);
                assertEquals(scalar.prices.callPrice[i], floats.prices.callPrice[i], 2e-4);
                assertEquals(scalar.prices.gamma[i], floats.prices.gamma[i], 2e-7);
            }
            assertThrows(IllegalArgumentException.class, () -> pipeline.process(ticks,
                    new FinancialResultsBuffer(1), 100, 1, .05, .2, MarketFinancialPipeline.Mode.VECTOR));
        }
    }
}
