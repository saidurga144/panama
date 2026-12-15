package com.panamatrix.pricing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlackScholesPricerTest {
    // The CDF approximation's small tail error propagates into option prices.
    private static final double TOLERANCE = 1.0e-5;

    @Test
    void matchesStandardOneYearAtTheMoneyReferenceValues() {
        OptionPricesAndGreeks result = BlackScholesPricer.price(
                new OptionInputs(100.0, 100.0, 1.0, 0.05, 0.20));

        assertEquals(10.45058357, result.callPrice(), TOLERANCE);
        assertEquals(5.57352602, result.putPrice(), TOLERANCE);
        assertEquals(0.63683065, result.callDelta(), TOLERANCE);
        assertEquals(-0.36316935, result.putDelta(), TOLERANCE);
        assertEquals(0.01876202, result.gamma(), TOLERANCE);
        assertEquals(37.52403469, result.vega(), TOLERANCE);
        assertEquals(-6.41402755, result.callTheta(), TOLERANCE);
        assertEquals(-1.65788042, result.putTheta(), TOLERANCE);
        assertEquals(53.23248155, result.callRho(), TOLERANCE);
        assertEquals(-41.89046090, result.putRho(), TOLERANCE);
    }

    @Test
    void rejectsInvalidInputs() {
        assertThrows(IllegalArgumentException.class,
                () -> new OptionInputs(0.0, 100.0, 1.0, 0.05, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> new OptionInputs(100.0, -1.0, 1.0, 0.05, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> new OptionInputs(100.0, 100.0, 0.0, 0.05, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> new OptionInputs(100.0, 100.0, 1.0, 0.05, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new OptionInputs(Double.NaN, 100.0, 1.0, 0.05, 0.20));
    }
}
