package com.panamatrix.benchmark;

import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.marketdata.*;
import com.panamatrix.pricing.*;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

/** Acceptance workloads with reusable buffers and identical inputs for each implementation. */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class Week3AcceptanceBenchmark {
    @State(Scope.Thread)
    public static class Pricing {
        @Param({"1000", "10000", "100000"}) public int size;
        double[] spots;
        BatchPricingResult out;
        FloatVectorBlackScholesEngine.Workspace workspace;
        @Setup public void setup() {
            spots = new double[size]; out = new BatchPricingResult(size);
            workspace = new FloatVectorBlackScholesEngine.Workspace(size);
            for (int i = 0; i < size; i++) spots[i] = 80 + (i % 257) * .16;
        }
    }
    @State(Scope.Thread)
    public static class Ingestion {
        @Param({"1000", "10000", "100000"}) public int size;
        MarketTick[] input, objects;
        MarketDataBuffer buffer;
        @Setup public void setup() {
            input = new MarketTick[size]; objects = new MarketTick[size];
            var generator = generator();
            for (int i = 0; i < size; i++) input[i] = generator.nextTick();
            buffer = new MarketDataBuffer(size);
        }
        @TearDown public void close() { buffer.close(); }
    }
    @State(Scope.Thread)
    public static class Pipeline {
        @Param({"1000", "10000", "100000"}) public int size;
        MarketDataBuffer buffer;
        FinancialResultsBuffer out;
        MarketFinancialPipeline pipeline;
        @Setup public void setup() {
            buffer = new MarketDataBuffer(size); out = new FinancialResultsBuffer(size);
            pipeline = new MarketFinancialPipeline();
            new MarketDataIngestionService().ingestBatch(generator(), buffer, size);
        }
        @TearDown public void close() { buffer.close(); }
    }
    private static MockMarketDataGenerator generator() { return new MockMarketDataGenerator(42, 1700000000000L, 1000); }

    @Benchmark public Object objectIngestion(Ingestion s) {
        for (int i = 0; i < s.size; i++) {
            var t = s.input[i];
            s.objects[i] = new MarketTick(t.symbolId(), t.price(), t.volume(), t.timestamp(), t.bid(), t.ask());
        }
        return s.objects;
    }
    @Benchmark public Object offHeapIngestion(Ingestion s) {
        s.buffer.clear();
        for (var t : s.input) s.buffer.append(t.symbolId(), t.price(), t.volume(), t.timestamp(), t.bid(), t.ask());
        return s.buffer;
    }
    @Benchmark public Object scalarPrices(Pricing s) {
        for (int i = 0; i < s.size; i++) {
            var p = BlackScholesEngine.price(s.spots[i], 100, 1, .05, .2);
            s.out.callPrice[i] = p.callPrice(); s.out.putPrice[i] = p.putPrice();
        }
        return s.out;
    }
    @Benchmark public Object vectorPrices(Pricing s) {
        VectorBlackScholesEngine.pricesOnly(s.spots, s.size, 100, 1, .05, .2, s.out); return s.out;
    }
    @Benchmark public Object floatPrices(Pricing s) {
        FloatVectorBlackScholesEngine.pricesOnly(s.spots, s.size, 100, 1, .05, .2, s.out, s.workspace); return s.out;
    }
    @Benchmark public Object scalarGreeks(Pricing s) {
        for (int i = 0; i < s.size; i++) {
            var g = GreeksEngine.calculate(s.spots[i], 100, 1, .05, .2);
            s.out.callDelta[i] = g.callDelta(); s.out.putDelta[i] = g.putDelta(); s.out.gamma[i] = g.gamma();
            s.out.vega[i] = g.callVega(); s.out.callTheta[i] = g.callTheta(); s.out.putTheta[i] = g.putTheta();
        }
        return s.out;
    }
    @Benchmark public Object vectorGreeks(Pricing s) {
        VectorBlackScholesEngine.greeksOnly(s.spots, s.size, 100, 1, .05, .2, s.out); return s.out;
    }
    @Benchmark public Object floatGreeks(Pricing s) {
        FloatVectorBlackScholesEngine.greeksOnly(s.spots, s.size, 100, 1, .05, .2, s.out, s.workspace); return s.out;
    }
    private Object process(Pipeline s, MarketFinancialPipeline.Mode mode, boolean generate) {
        if (generate) {
            s.buffer.clear();
            new MarketDataIngestionService().ingestBatch(generator(), s.buffer, s.size);
        }
        s.pipeline.process(s.buffer, s.out, 100, 1, .05, .2, mode);
        return s.out;
    }
    @Benchmark public Object scalarPipeline(Pipeline s) { return process(s, MarketFinancialPipeline.Mode.SCALAR, false); }
    @Benchmark public Object vectorPipeline(Pipeline s) { return process(s, MarketFinancialPipeline.Mode.VECTOR, false); }
    @Benchmark public Object floatPipeline(Pipeline s) { return process(s, MarketFinancialPipeline.Mode.FLOAT_VECTOR, false); }
    @Benchmark public Object scalarEndToEnd(Pipeline s) { return process(s, MarketFinancialPipeline.Mode.SCALAR, true); }
    @Benchmark public Object vectorEndToEnd(Pipeline s) { return process(s, MarketFinancialPipeline.Mode.VECTOR, true); }
    @Benchmark public Object floatEndToEnd(Pipeline s) { return process(s, MarketFinancialPipeline.Mode.FLOAT_VECTOR, true); }
}
