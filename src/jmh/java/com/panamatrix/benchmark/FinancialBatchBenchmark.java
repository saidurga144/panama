package com.panamatrix.benchmark;

import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.pricing.*;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class FinancialBatchBenchmark {
    @Param({"1024", "16384"}) public int size;
    private double[] spots;
    private BatchPricingResult out;
    static double spotAt(int i) { return 80 + (i % 257) * .16; }

    @Setup public void setup() {
        spots = new double[size]; out = new BatchPricingResult(size);
        for (int i = 0; i < size; i++) spots[i] = spotAt(i);
    }

    @Benchmark public Object scalarPrices() {
        for (int i = 0; i < size; i++) {
            var p = BlackScholesEngine.price(spots[i], 100, 1, .05, .2);
            out.callPrice[i] = p.callPrice(); out.putPrice[i] = p.putPrice();
        }
        return out;
    }

    @Benchmark public Object vectorPrices() {
        VectorBlackScholesEngine.pricesOnly(spots, size, 100, 1, .05, .2, out);
        return out;
    }

    @Benchmark public Object scalarGreeks() {
        for (int i = 0; i < size; i++) {
            var g = GreeksEngine.calculate(spots[i], 100, 1, .05, .2);
            out.callDelta[i] = g.callDelta(); out.putDelta[i] = g.putDelta(); out.vega[i] = g.callVega();
            out.callTheta[i] = g.callTheta(); out.putTheta[i] = g.putTheta();
        }
        return out;
    }

    @Benchmark public Object vectorGreeks() {
        VectorBlackScholesEngine.greeksOnly(spots, size, 100, 1, .05, .2, out);
        return out;
    }
}
