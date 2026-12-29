package com.panamatrix.pricing;

import com.panamatrix.greeks.GreeksEngine;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VectorBlackScholesEngineTest {
    @Test void matchesScalarIncludingTailsAndDeterministicCases() {
        int lanes = VectorBlackScholesEngine.laneCount();
        for (int n : new int[]{1, Math.max(2, lanes - 1), lanes, lanes + 1, 4097}) {
            double[] spots = new double[n];
            for (int i = 0; i < n; i++) spots[i] = 60 + (i % 101) * .8;
            for (double[] terms : new double[][]{{100, 1, .05, .2}, {100, 2, -.01, .35},
                    {100, 0, .05, .2}, {100, -1, .05, .2}, {100, 1, 0, 0}}) {
                var out = new BatchPricingResult(n);
                VectorBlackScholesEngine.price(spots, n, terms[0], terms[1], terms[2], terms[3], out);
                for (int i = 0; i < n; i++) {
                    var p = BlackScholesEngine.price(spots[i], terms[0], terms[1], terms[2], terms[3]);
                    var g = GreeksEngine.calculate(spots[i], terms[0], terms[1], terms[2], terms[3], p);
                    assertEquals(p.callPrice(), out.callPrice[i], 1e-9);
                    assertEquals(p.putPrice(), out.putPrice[i], 1e-9);
                    assertEquals(g.callDelta(), out.callDelta[i], 1e-12);
                    assertEquals(g.putDelta(), out.putDelta[i], 1e-12);
                    assertEquals(g.gamma(), out.gamma[i], 1e-12);
                    assertEquals(g.callVega(), out.vega[i], 1e-9);
                    assertEquals(g.callTheta(), out.callTheta[i], 1e-9);
                    assertEquals(g.putTheta(), out.putTheta[i], 1e-9);
                }
            }
        }
    }

    @Test void rejectsInvalidBatches() {
        var out = new BatchPricingResult(2);
        assertThrows(IllegalArgumentException.class, () -> VectorBlackScholesEngine.price(new double[]{1, 0}, 2, 1, 1, 0, .2, out));
        assertThrows(IllegalArgumentException.class, () -> VectorBlackScholesEngine.price(new double[]{1}, 2, 1, 1, 0, .2, out));
    }
}
