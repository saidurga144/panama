package com.panamatrix.pricing;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FloatVectorBlackScholesEngineTest {
    @Test void floatLanesAndScalarTailMatchDoubleWithinDocumentedTolerance() {
        int n = 4099;
        double[] spots = new double[n];
        for (int i = 0; i < n; i++) spots[i] = 70 + (i % 101) * .6;
        var reference = new BatchPricingResult(n);
        var actual = new BatchPricingResult(n);
        VectorBlackScholesEngine.price(spots, n, 100, 1, .05, .2, reference);
        assertTrue(FloatVectorBlackScholesEngine.price(spots, n, 100, 1, .05, .2, actual,
                new FloatVectorBlackScholesEngine.Workspace(n)));
        for (int i = 0; i < n; i++) {
            assertEquals(reference.callPrice[i], actual.callPrice[i], 2e-4);
            assertEquals(reference.putPrice[i], actual.putPrice[i], 2e-4);
            assertEquals(reference.callDelta[i], actual.callDelta[i], 2e-6);
            assertEquals(reference.putDelta[i], actual.putDelta[i], 2e-6);
            assertEquals(reference.gamma[i], actual.gamma[i], 2e-7);
            assertEquals(reference.vega[i], actual.vega[i], 2e-4);
            assertEquals(reference.callTheta[i], actual.callTheta[i], 1e-3);
            assertEquals(reference.putTheta[i], actual.putTheta[i], 1e-3);
        }
    }

    @Test void fallsBackForExpiredOrExtremeTerms() {
        double[] spots = new double[32];
        java.util.Arrays.fill(spots, 100);
        var out = new BatchPricingResult(spots.length);
        var workspace = new FloatVectorBlackScholesEngine.Workspace(spots.length);
        assertFalse(FloatVectorBlackScholesEngine.price(spots, spots.length, 100, -1, .05, .2, out, workspace));
        assertTrue(Double.isNaN(out.gamma[0]));
        assertFalse(FloatVectorBlackScholesEngine.price(spots, spots.length, 100, 1, .05, 20, out, workspace));
        assertTrue(Double.isFinite(out.callPrice[0]));
        assertThrows(IllegalArgumentException.class, () -> FloatVectorBlackScholesEngine.price(spots, 33, 100, 1, .05, .2, out, workspace));
    }
}
