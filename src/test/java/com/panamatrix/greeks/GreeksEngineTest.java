package com.panamatrix.greeks;

import com.panamatrix.pricing.BlackScholesEngine;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GreeksEngineTest {
    private double price(double s, double t, double v, boolean call) {
        var p = BlackScholesEngine.price(s, 100, t, .05, v);
        return call ? p.callPrice() : p.putPrice();
    }

    @Test void agreesWithCentralFiniteDifferences() {
        double s = 105, t = 1.3, v = .25, h = 1e-4;
        var g = GreeksEngine.calculate(s, 100, t, .05, v);
        for (boolean call : new boolean[]{true, false}) {
            double delta = (price(s + h, t, v, call) - price(s - h, t, v, call)) / (2 * h);
            double vega = (price(s, t, v + h, call) - price(s, t, v - h, call)) / (2 * h);
            double theta = -(price(s, t + h, v, call) - price(s, t - h, v, call)) / (2 * h);
            assertEquals(delta, call ? g.callDelta() : g.putDelta(), 2e-4);
            assertEquals(vega, call ? g.callVega() : g.putVega(), 2e-4);
            assertEquals(theta, call ? g.callTheta() : g.putTheta(), 2e-4);
        }
        assertTrue(g.callDelta() >= 0 && g.callDelta() <= 1);
        assertTrue(g.putDelta() >= -1 && g.putDelta() <= 0);
        assertTrue(g.callVega() >= 0);
        double gamma = (price(s + h, t, v, true) - 2 * price(s, t, v, true) + price(s - h, t, v, true)) / (h * h);
        assertEquals(gamma, g.gamma(), 3e-4);
        assertEquals(g.callVega() / 100, g.callVegaPerPercentagePoint());
        assertEquals(g.putTheta() / 365, g.putThetaPerDay());
    }

    @Test void deterministicConventions() {
        var expiry = GreeksEngine.calculate(110, 100, 0, .05, .2);
        assertEquals(1, expiry.callDelta());
        assertEquals(0, expiry.callVega());
        assertTrue(Double.isNaN(expiry.callTheta()));
        assertEquals(expiry, GreeksEngine.calculate(110, 100, -1, .05, .2));
        var kink = GreeksEngine.calculate(100, 100, 1, 0, 0);
        assertTrue(Double.isNaN(kink.callDelta()));
        assertTrue(kink.callVega() > 0);
    }
}
