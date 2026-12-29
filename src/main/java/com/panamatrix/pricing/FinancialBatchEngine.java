package com.panamatrix.pricing;

import com.panamatrix.greeks.GreeksEngine;

/** Common sequential kernel for both standalone and parallel batch processing. */
public final class FinancialBatchEngine {
    public enum Mode { SCALAR, VECTOR }
    private FinancialBatchEngine() {}

    public static void calculate(double[] spots, int from, int to, double strike, double years, double rate,
                                 double volatility, BatchPricingResult out, Mode mode) {
        if (spots == null || out == null || mode == null || from < 0 || to < from
                || to > spots.length || to > out.capacity()) throw new IllegalArgumentException("Invalid financial range");
        if (mode == Mode.VECTOR) {
            VectorBlackScholesEngine.priceRange(spots, from, to - from, strike, years, rate, volatility, out);
        } else {
            for (int i = from; i < to; i++) {
                var p = BlackScholesEngine.price(spots[i], strike, years, rate, volatility);
                out.set(i, p, GreeksEngine.calculate(spots[i], strike, years, rate, volatility, p));
            }
        }
    }
}
