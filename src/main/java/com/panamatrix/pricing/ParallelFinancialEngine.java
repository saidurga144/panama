package com.panamatrix.pricing;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.marketdata.RangeDispatcher;
import com.panamatrix.marketdata.RangeExecution;

/** Parallel batch pricing with disjoint output ranges and ordered failure reporting. */
public final class ParallelFinancialEngine {
    private final BatchProcessor pool;
    public ParallelFinancialEngine(BatchProcessor pool) { this.pool = java.util.Objects.requireNonNull(pool); }

    public RangeExecution calculate(double[] spots, int length, int batchSize, double strike, double years,
                                    double rate, double volatility, BatchPricingResult out,
                                    FinancialBatchEngine.Mode mode) throws InterruptedException {
        if (spots == null || out == null || mode == null || length < 0 || length > spots.length || length > out.capacity())
            throw new IllegalArgumentException("Invalid financial batch");
        BlackScholesEngine.price(1, strike, years, rate, volatility);
        return RangeDispatcher.execute(pool, length, batchSize, (from, to, workspace) ->
                FinancialBatchEngine.calculate(spots, from, to, strike, years, rate, volatility, out, mode));
    }
}
