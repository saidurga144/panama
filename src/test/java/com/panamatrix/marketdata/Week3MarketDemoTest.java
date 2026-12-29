package com.panamatrix.marketdata;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Week3MarketDemoTest {
    @Test void processesOneHundredThousandTicksInReusableBatches() {
        var result = Week3MarketDemo.run(new Week3MarketDemo.Config(100_000, 4096, 42,
                MarketFinancialPipeline.Mode.FLOAT_VECTOR, true));
        assertEquals(25, result.batches());
        assertEquals(4096 * 48L, result.offHeapBufferBytes());
        assertTrue(result.ticksPerSecond() > 0);
        assertTrue(result.p99PipelineBatchMs() >= result.p95PipelineBatchMs());
        assertTrue(result.maxAbsoluteErrorVsScalar() < .002);
    }
    @Test void seededRunsHaveTheSameChecksum() {
        var config = new Week3MarketDemo.Config(1001, 100, 7, MarketFinancialPipeline.Mode.VECTOR, true);
        var a = Week3MarketDemo.run(config); var b = Week3MarketDemo.run(config);
        assertEquals(a.callPriceChecksum(), b.callPriceChecksum(), 1e-9);
        assertTrue(a.maxAbsoluteErrorVsScalar() < 1e-9);
    }
    @Test void supportsConfigurableInstrumentUniverses() {
        var generator = new MockMarketDataGenerator(42, 1000, 1000, 12);
        var ids = new java.util.HashSet<Integer>();
        for (int i = 0; i < 1000; i++) ids.add(generator.nextTick().symbolId());
        assertEquals(12, ids.size());
        assertEquals("AAPL", MockMarketDataGenerator.symbolName(0));
        assertEquals("SIM-11", MockMarketDataGenerator.symbolName(11));
        assertThrows(IllegalArgumentException.class, () -> new MockMarketDataGenerator(42, 1000, 1000, 0));
    }
}
