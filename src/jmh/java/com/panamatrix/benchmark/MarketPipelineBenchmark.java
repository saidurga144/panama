package com.panamatrix.benchmark;

import com.panamatrix.marketdata.*;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class MarketPipelineBenchmark {
    @Param({"1024", "16384"}) public int size;
    private MarketDataBuffer ticks;
    private FinancialResultsBuffer out;
    private final MarketFinancialPipeline pipeline = new MarketFinancialPipeline();

    @Setup public void setup() {
        ticks = new MarketDataBuffer(size);
        new MarketDataIngestionService().ingestBatch(new MockMarketDataGenerator(42, 1_700_000_000_000L, 1000), ticks, size);
        out = new FinancialResultsBuffer(size);
    }

    @TearDown public void tearDown() { ticks.close(); }
    @Benchmark public Object scalarPipeline() {
        pipeline.process(ticks, out, 100, 1, .05, .2, MarketFinancialPipeline.Mode.SCALAR);
        return out;
    }
    @Benchmark public Object vectorPipeline() {
        pipeline.process(ticks, out, 100, 1, .05, .2, MarketFinancialPipeline.Mode.VECTOR);
        return out;
    }
}
