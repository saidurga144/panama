package com.panamatrix.marketdata;

import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.pricing.BlackScholesEngine;
import com.panamatrix.pricing.VectorBlackScholesEngine;
import com.panamatrix.pricing.FloatVectorBlackScholesEngine;

/** Synchronously prices a tick batch into caller-owned reusable output. */
public final class MarketFinancialPipeline {
    public enum Mode { SCALAR, VECTOR, FLOAT_VECTOR }

    public void process(MarketDataBuffer ticks, FinancialResultsBuffer out, double strike, double years,
                        double rate, double volatility, Mode mode) {
        if (ticks == null || out == null || mode == null || ticks.size() > out.capacity())
            throw new IllegalArgumentException("Invalid pipeline buffers or mode");
        BlackScholesEngine.price(1, strike, years, rate, volatility);
        long start = System.nanoTime();
        out.size = 0; out.rejected = 0; out.latencyNanos = 0;
        int count = 0;
        var reader = ticks.reader();
        while (reader.next()) {
            double spot = reader.price();
            if (!Double.isFinite(spot) || spot <= 0) { out.rejected++; continue; }
            out.symbolIds[count] = reader.symbolId();
            out.timestamps[count] = reader.timestamp();
            out.volumes[count] = reader.volume();
            out.spots[count] = spot;
            count++;
        }
        if (mode == Mode.VECTOR) {
            VectorBlackScholesEngine.price(out.spots, count, strike, years, rate, volatility, out.prices);
        } else if (mode == Mode.FLOAT_VECTOR) {
            FloatVectorBlackScholesEngine.price(out.spots, count, strike, years, rate, volatility, out.prices, out.floatWorkspace());
        } else {
            for (int i = 0; i < count; i++) {
                var p = BlackScholesEngine.price(out.spots[i], strike, years, rate, volatility);
                out.prices.set(i, p, GreeksEngine.calculate(out.spots[i], strike, years, rate, volatility, p));
            }
        }
        out.size = count;
        out.latencyNanos = System.nanoTime() - start;
    }
}
