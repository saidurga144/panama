package com.panamatrix.marketdata;

import com.panamatrix.pricing.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParallelFinancialTest {
    @Test void scalarAndVectorParallelMatchSequentialWithTails() throws Exception {
        int n = 4099;
        double[] spots = new double[n];
        for (int i = 0; i < n; i++) spots[i] = 70 + (i % 91) * .7;
        var reference = new BatchPricingResult(n);
        FinancialBatchEngine.calculate(spots, 0, n, 100, 1, .05, .2, reference, FinancialBatchEngine.Mode.SCALAR);
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 3, 0)) {
            var engine = new ParallelFinancialEngine(pool);
            for (var mode : FinancialBatchEngine.Mode.values()) {
                var out = new BatchPricingResult(n);
                var result = engine.calculate(spots, n, 127, 100, 1, .05, .2, out, mode);
                assertEquals(n, result.completedUnits());
                assertTrue(result.failures().isEmpty());
                for (int i = 0; i < n; i++) {
                    assertEquals(reference.callPrice[i], out.callPrice[i], 1e-9);
                    assertEquals(reference.putDelta[i], out.putDelta[i], 1e-12);
                    assertEquals(reference.vega[i], out.vega[i], 1e-9);
                    assertEquals(reference.putTheta[i], out.putTheta[i], 1e-9);
                }
            }
        }
    }

    @Test void isolatesFailedRanges() throws Exception {
        double[] spots = {100, 101, -1, 103, 104, 105};
        try (var pool = new BatchProcessor(1, 1, 0)) {
            var result = new ParallelFinancialEngine(pool).calculate(spots, 6, 2, 100, 1, .05, .2,
                    new BatchPricingResult(6), FinancialBatchEngine.Mode.VECTOR);
            assertEquals(4, result.completedUnits());
            assertEquals(2, result.failedUnits());
            assertEquals(2, result.failures().getFirst().offset());
        }
    }

    @Test void generatedBatchesAreOrderedAndReproducible() throws Exception {
        int n = 1003;
        var a = new FinancialResultsBuffer(n);
        var b = new FinancialResultsBuffer(n);
        try (var one = new BatchProcessor(1, 2, 128);
             var many = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 3, 128)) {
            var x = new ConcurrentMarketDataProcessor(one).generateAndProcess(n, 42, 1000, 128, a,
                    100, 1, .05, .2, FinancialBatchEngine.Mode.SCALAR);
            var y = new ConcurrentMarketDataProcessor(many).generateAndProcess(n, 42, 1000, 128, b,
                    100, 1, .05, .2, FinancialBatchEngine.Mode.VECTOR);
            assertEquals(n, x.processed()); assertEquals(n, y.processed());
            assertEquals(0, y.rejected());
            for (int i = 0; i < n; i++) {
                assertEquals(a.symbolIds[i], b.symbolIds[i]);
                assertEquals(1000 + i, b.timestamps[i]);
                assertEquals(a.spots[i], b.spots[i]);
                assertEquals(a.prices.callPrice[i], b.prices.callPrice[i], 1e-9);
            }
        }
    }

    @Test void processesConfinedInputOnOwnerThread() throws Exception {
        try (var input = new MarketDataBuffer(257); var pool = new BatchProcessor(Math.min(2, Runtime.getRuntime().availableProcessors()), 2, 0)) {
            new MarketDataIngestionService().ingestBatch(new MockMarketDataGenerator(42, 1000, 1000), input, 257);
            var expected = new FinancialResultsBuffer(257);
            var actual = new FinancialResultsBuffer(257);
            new MarketFinancialPipeline().process(input, expected, 100, 1, .05, .2, MarketFinancialPipeline.Mode.VECTOR);
            var result = new ConcurrentMarketDataProcessor(pool).process(input, actual, 31, 100, 1, .05, .2,
                    FinancialBatchEngine.Mode.VECTOR);
            assertEquals(257, result.processed());
            for (int i = 0; i < 257; i++) assertEquals(expected.prices.putTheta[i], actual.prices.putTheta[i], 1e-9);
        }
    }
}
