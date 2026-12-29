package com.panamatrix.benchmark;

import com.panamatrix.marketdata.*;
import com.panamatrix.pricing.*;
import com.panamatrix.simulation.*;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

/** Each invocation processes a complete batch or simulation using reusable output storage. */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class Week4Benchmarks {
    static final int PRICE_BATCH = 8192, PATH_BATCH = 32768, TICK_BATCH = 4096;
    static final OptionInputs INPUTS = new OptionInputs(100, 100, 1, .05, .2);

    @State(Scope.Thread)
    public static class Prices {
        @Param({"10000", "100000", "1000000"}) public int size;
        @Param({"SCALAR", "VECTOR"}) public String mode;
        double[] spots;
        BatchPricingResult output;
        FinancialBatchEngine.Mode engine;
        @Setup public void setup() {
            spots = new double[size];
            for (int i = 0; i < size; i++) spots[i] = 80 + (i % 257) * .16;
            output = new BatchPricingResult(size);
            engine = FinancialBatchEngine.Mode.valueOf(mode);
        }
    }

    @State(Scope.Thread)
    public static class Pool {
        @Param({"1", "2", "4", "8", "16"}) public int workers;
        BatchProcessor pool;
        @Setup public void setup() {
            pool = new BatchProcessor(workers, workers * 2, 0);
            BenchmarkTelemetry.pool = pool;
        }
        @TearDown public void close() { BenchmarkTelemetry.pool = null; pool.close(); }
    }

    @State(Scope.Thread)
    public static class MarketPool {
        @Param({"1", "2", "4", "8", "16"}) public int workers;
        BatchProcessor pool;
        @Setup public void setup() {
            pool = new BatchProcessor(workers, workers * 2, TICK_BATCH);
            BenchmarkTelemetry.pool = pool;
        }
        @TearDown public void close() { BenchmarkTelemetry.pool = null; pool.close(); }
    }

    @State(Scope.Thread)
    public static class Paths {
        @Param({"100000", "1000000"}) public long paths;
        @Param({"SCALAR", "VECTOR"}) public String mode;
    }

    @State(Scope.Thread)
    public static class Ticks {
        @Param({"10000", "100000", "1000000"}) public int size;
        @Param({"SCALAR", "VECTOR"}) public String mode;
        FinancialResultsBuffer output;
        FinancialBatchEngine.Mode engine;
        @Setup public void setup() {
            output = new FinancialResultsBuffer(size);
            engine = FinancialBatchEngine.Mode.valueOf(mode);
        }
    }

    @Benchmark public BatchPricingResult sequentialFinancial(Prices p) {
        FinancialBatchEngine.calculate(p.spots, 0, p.size, 100, 1, .05, .2, p.output, p.engine);
        return p.output;
    }

    @Benchmark public BatchPricingResult parallelFinancial(Prices p, Pool pool) throws InterruptedException {
        var r = new ParallelFinancialEngine(pool.pool).calculate(p.spots, p.size, PRICE_BATCH,
                100, 1, .05, .2, p.output, p.engine);
        if (!r.failures().isEmpty()) throw new IllegalStateException(r.failures().toString());
        return p.output;
    }

    @Benchmark public MonteCarloResult sequentialMonteCarlo(Paths p) {
        return p.mode.equals("SCALAR")
                ? new ScalarMonteCarlo().simulate(INPUTS, ScalarMonteCarlo.Type.CALL, p.paths, 42)
                : new VectorMonteCarlo().simulate(INPUTS, ScalarMonteCarlo.Type.CALL, p.paths, 42);
    }

    @Benchmark public ParallelMonteCarloResult parallelMonteCarlo(Paths p, Pool pool) throws InterruptedException {
        return new ParallelMonteCarlo(pool.pool).simulate(INPUTS, ScalarMonteCarlo.Type.CALL, p.paths,
                PATH_BATCH, 42, ParallelMonteCarlo.Mode.valueOf(p.mode));
    }

    @Benchmark public ProcessingResult parallelMarket(Ticks p, MarketPool pool) throws InterruptedException {
        var r = new ConcurrentMarketDataProcessor(pool.pool).generateAndProcess(p.size, 42, 1700000000000L,
                TICK_BATCH, p.output, 100, 1, .05, .2, p.engine);
        if (r.processed() != p.size || r.rejected() != 0) throw new IllegalStateException(r.toString());
        return r;
    }
}
