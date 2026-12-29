package com.panamatrix.simulation;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.marketdata.ConcurrentMarketDataProcessor;
import com.panamatrix.marketdata.RangeDispatcher;
import com.panamatrix.pricing.BlackScholesEngine;
import com.panamatrix.pricing.OptionInputs;

/** Independent seeded batches, merged in index order with the parallel variance formula. */
public final class ParallelMonteCarlo {
    public enum Mode { SCALAR, VECTOR }
    private final BatchProcessor pool;
    public ParallelMonteCarlo(BatchProcessor pool) { this.pool = java.util.Objects.requireNonNull(pool); }

    public static long streamSeed(long seed, int batchIndex) {
        return ConcurrentMarketDataProcessor.mix(seed + 0x9e3779b97f4a7c15L * (batchIndex + 1L));
    }

    public ParallelMonteCarloResult simulate(OptionInputs inputs, ScalarMonteCarlo.Type type, long paths,
            int batchSize, long seed, Mode mode) throws InterruptedException {
        if (inputs == null || type == null || mode == null || paths < 2 || batchSize < 2)
            throw new IllegalArgumentException("Invalid parallel simulation configuration");
        long batches = paths / batchSize + (paths % batchSize == 0 ? 0 : 1);
        if (paths % batchSize == 1 && batches > 1) batches--;
        if (batches > 1_000_000) throw new IllegalArgumentException("Too many simulation batches");
        int count = (int) batches;
        long base = paths / count, extra = paths % count;
        var partials = new MonteCarloResult[count];
        var execution = RangeDispatcher.execute(pool, count, 1, (from, to, workspace) -> {
            long n = base + (from < extra ? 1 : 0);
            long batchSeed = streamSeed(seed, from);
            partials[from] = mode == Mode.SCALAR
                    ? new ScalarMonteCarlo().simulate(inputs, type, n, batchSeed)
                    : new VectorMonteCarlo().simulate(inputs, type, n, batchSeed);
        });
        if (!execution.failures().isEmpty())
            throw new IllegalStateException("Monte Carlo batch failed: " + execution.failures().getFirst().reason());
        long merged = 0;
        double mean = 0, m2 = 0;
        for (var partial : partials) {
            long n = partial.paths(), total = Math.addExact(merged, n);
            double delta = partial.price() - mean;
            double batchM2 = partial.standardError() * partial.standardError() * (double) n * (n - 1.0);
            m2 += batchM2 + delta * delta * ((double) merged * n / total);
            mean += delta * ((double) n / total);
            merged = total;
        }
        double error = Math.sqrt(Math.max(0, m2 / (merged - 1.0)) / merged);
        var analytic = BlackScholesEngine.price(inputs.spot(), inputs.strike(), inputs.yearsToMaturity(),
                inputs.riskFreeRate(), inputs.volatility());
        double theoretical = type == ScalarMonteCarlo.Type.CALL ? analytic.callPrice() : analytic.putPrice();
        return new ParallelMonteCarloResult(mean, error, paths, seed, batchSize, theoretical,
                Math.abs(mean - theoretical), mean - 1.96 * error, mean + 1.96 * error);
    }
}
