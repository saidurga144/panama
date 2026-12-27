package com.panamatrix;

import com.panamatrix.config.EngineConfig;
import com.panamatrix.memory.FloatBuffer;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.simulation.ScalarMonteCarlo;

/** Runs the Week 1 memory and simulation components with modest defaults. */
public final class WeekOneDemo {
    private WeekOneDemo() {}

    public static void main(String[] args) {
        EngineConfig config = EngineConfig.fromSystemProperties();
        FloatBuffer buffer = FloatBuffer.allocateConfigured(config);
        try (buffer) {
            buffer.set(0, 100.0f);
            System.out.printf("Off-heap bytes: %d, first value: %.2f%n", buffer.byteSize(), buffer.get(0));
        }
        System.out.printf("Arena alive after close: %s%n", buffer.isAlive());
        var result = new ScalarMonteCarlo().simulate(
                new OptionInputs(100, 100, 1, 0.05, 0.20), ScalarMonteCarlo.Type.CALL, 100_000, config.seed());
        System.out.printf("Call estimate: %.6f, standard error: %.6f, paths: %d%n",
                result.price(), result.standardError(), result.paths());
    }
}
