package com.panamatrix.simulation;

import com.panamatrix.pricing.OptionInputs;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VectorMonteCarloTest {
    private final ScalarMonteCarlo scalar = new ScalarMonteCarlo();
    private final VectorMonteCarlo vector = new VectorMonteCarlo();
    private final OptionInputs inputs = new OptionInputs(100, 100, 1, 0.05, 0.20);

    @Test void matchesScalarForCallsPutsAndTails() {
        int lanes = VectorMonteCarlo.laneCount();
        long[] sizes = {2, Math.max(2, lanes - 1), lanes, lanes + 1, 4095, 4096, 4097, 100_003};
        for (long size : sizes) {
            for (ScalarMonteCarlo.Type type : ScalarMonteCarlo.Type.values()) {
                var expected = scalar.simulate(inputs, type, size, 42);
                var actual = vector.simulate(inputs, type, size, 42);
                assertEquals(expected.price(), actual.price(), 1e-10, "price, paths=" + size);
                assertEquals(expected.standardError(), actual.standardError(), 1e-10, "error, paths=" + size);
                assertEquals(size, actual.paths());
                assertEquals(42, actual.seed());
            }
        }
    }

    @Test void validatesInputsAndIsReproducible() {
        assertThrows(IllegalArgumentException.class, () -> vector.simulate(inputs, null, 10, 42));
        assertThrows(IllegalArgumentException.class, () -> vector.simulate(null, ScalarMonteCarlo.Type.CALL, 10, 42));
        assertThrows(IllegalArgumentException.class, () -> vector.simulate(inputs, ScalarMonteCarlo.Type.CALL, 1, 42));
        var first = vector.simulate(inputs, ScalarMonteCarlo.Type.CALL, 5000, 7);
        var second = vector.simulate(inputs, ScalarMonteCarlo.Type.CALL, 5000, 7);
        // Vector intrinsics may round differently across JVM compilation tiers.
        assertEquals(first.price(), second.price(), 1e-12);
        assertEquals(first.standardError(), second.standardError(), 1e-12);
        assertEquals(first.paths(), second.paths());
        assertEquals(first.seed(), second.seed());
    }
}
