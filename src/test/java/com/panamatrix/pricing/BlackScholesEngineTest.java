package com.panamatrix.pricing;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BlackScholesEngineTest {
    @Test void referenceAndPutCallParity() {
        var p = BlackScholesEngine.price(100, 100, 1, .05, .2);
        assertEquals(10.45058357, p.callPrice(), 1e-5);
        assertEquals(5.57352602, p.putPrice(), 1e-5);
        for (double s : new double[]{50, 90, 100, 120, 200}) {
            var q = BlackScholesEngine.price(s, 100, 2, -.01, .35);
            assertEquals(s - 100 * Math.exp(.02), q.callPrice() - q.putPrice(), 1e-10);
            assertTrue(q.callPrice() >= 0 && q.putPrice() >= 0);
        }
    }

    @Test void expiryDeterministicAndInvalidInputs() {
        assertEquals(10, BlackScholesEngine.price(110, 100, 0, .05, .2).callPrice());
        assertEquals(10, BlackScholesEngine.price(90, 100, 0, .05, .2).putPrice());
        var deterministic = BlackScholesEngine.price(100, 100, 1, .05, 0);
        assertEquals(100 - 100 * Math.exp(-.05), deterministic.callPrice(), 1e-12);
        assertEquals(0, deterministic.putPrice());
        assertThrows(IllegalArgumentException.class, () -> BlackScholesEngine.price(0, 100, 1, .05, .2));
        assertEquals(10, BlackScholesEngine.price(110, 100, -1, .05, .2).callPrice());
        assertThrows(IllegalArgumentException.class, () -> BlackScholesEngine.price(100, 100, 1, .05, Double.NaN));
    }

    @Test void extremeButFiniteInputsRemainFinite() {
        for (double spot : new double[]{1e-100, 1e-10, 1, 100, 1e10, 1e100}) {
            for (double volatility : new double[]{0, .000001, .2, 5, 100}) {
                var p = BlackScholesEngine.price(spot, 100, 1, .05, volatility);
                assertTrue(Double.isFinite(p.callPrice()) && Double.isFinite(p.putPrice()));
                assertTrue(p.callPrice() >= 0 && p.putPrice() >= 0);
                assertEquals(spot - 100 * Math.exp(-.05), p.callPrice() - p.putPrice(), Math.max(1e-10, spot * 1e-14));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> BlackScholesEngine.price(100, 100, Double.NaN, .05, .2));
    }
}
