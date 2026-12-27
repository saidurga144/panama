package com.panamatrix.simulation;

import com.panamatrix.pricing.BlackScholesPricer;
import com.panamatrix.pricing.OptionInputs;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScalarMonteCarloTest {
    private final OptionInputs inputs = new OptionInputs(100, 100, 1, 0.05, 0.20);
    private final ScalarMonteCarlo engine = new ScalarMonteCarlo();

    @Test void reproducibleAndConsistentWithAnalyticPrices() {
        for (ScalarMonteCarlo.Type type : ScalarMonteCarlo.Type.values()) {
            MonteCarloResult result = engine.simulate(inputs, type, 200_000, 42);
            assertEquals(result, engine.simulate(inputs, type, 200_000, 42));
            var analytic = BlackScholesPricer.price(inputs);
            double expected = type == ScalarMonteCarlo.Type.CALL ? analytic.callPrice() : analytic.putPrice();
            assertTrue(result.standardError() > 0);
            assertEquals(expected, result.price(), 5 * result.standardError());
        }
    }

    @Test void rejectsInvalidWorkloads() {
        assertThrows(IllegalArgumentException.class, () -> engine.simulate(inputs, ScalarMonteCarlo.Type.CALL, 1, 42));
        assertThrows(IllegalArgumentException.class, () -> engine.simulate(inputs, null, 10, 42));
    }
}
