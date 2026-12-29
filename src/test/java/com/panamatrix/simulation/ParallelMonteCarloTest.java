package com.panamatrix.simulation;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.pricing.OptionInputs;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParallelMonteCarloTest {
    private final OptionInputs inputs = new OptionInputs(100, 100, 1, .05, .2);

    @Test void deterministicAcrossWorkersAndConsistentWithBlackScholes() throws Exception {
        try (var one = new BatchProcessor(1, 2, 0);
             var many = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            for (var type : ScalarMonteCarlo.Type.values()) {
                var a = new ParallelMonteCarlo(one).simulate(inputs, type, 200_003, 10_000, 42, ParallelMonteCarlo.Mode.SCALAR);
                var b = new ParallelMonteCarlo(many).simulate(inputs, type, 200_003, 10_000, 42, ParallelMonteCarlo.Mode.SCALAR);
                var v = new ParallelMonteCarlo(many).simulate(inputs, type, 200_003, 10_000, 42, ParallelMonteCarlo.Mode.VECTOR);
                assertEquals(a, b);
                assertEquals(a.price(), v.price(), 1e-10);
                assertEquals(a.standardError(), v.standardError(), 1e-10);
                assertTrue(a.absoluteError() < 5 * a.standardError());
                assertEquals(a.price() - 1.96 * a.standardError(), a.confidenceLow());
                assertEquals(a.price() + 1.96 * a.standardError(), a.confidenceHigh());
            }
        }
    }

    @Test void handlesSinglePathRemaindersAndValidates() throws Exception {
        try (var pool = new BatchProcessor(1, 1, 0)) {
            var engine = new ParallelMonteCarlo(pool);
            for (long paths : new long[]{2, 3, 4, 5, 11}) {
                var r = engine.simulate(inputs, ScalarMonteCarlo.Type.CALL, paths, 2, 7, ParallelMonteCarlo.Mode.SCALAR);
                assertEquals(paths, r.paths());
                assertTrue(Double.isFinite(r.standardError()));
            }
            assertThrows(IllegalArgumentException.class, () ->
                    engine.simulate(inputs, ScalarMonteCarlo.Type.CALL, 1, 2, 7, ParallelMonteCarlo.Mode.SCALAR));
        }
    }
}
