package com.panamatrix.simulation;

import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.OptionInputs;
import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.util.SplittableRandom;

/** Batch native payoff computation with the same seeded Java random stream as the baseline. */
public final class NativeMonteCarlo {
    private static final int BATCH_SIZE = 4096;
    private final NativeMathLibrary library;

    public NativeMonteCarlo(NativeMathLibrary library) {
        this.library = java.util.Objects.requireNonNull(library);
    }

    public static long scratchBytes() { return 2L * BATCH_SIZE * Double.BYTES; }

    public MonteCarloResult simulate(OptionInputs inputs, ScalarMonteCarlo.Type type, long paths, long seed) {
        if (inputs == null || type == null) throw new IllegalArgumentException("inputs and type are required");
        if (paths < 2) throw new IllegalArgumentException("paths must be at least two");
        double t = inputs.yearsToMaturity();
        double sigma = inputs.volatility();
        double drift = (inputs.riskFreeRate() - 0.5 * sigma * sigma) * t;
        double diffusion = sigma * Math.sqrt(t);
        double discount = library.discountFactor(inputs.riskFreeRate(), t);
        SplittableRandom random = new SplittableRandom(seed);
        double mean = 0, m2 = 0;
        try (Arena scratch = Arena.ofConfined()) {
            var normals = scratch.allocate(ValueLayout.JAVA_DOUBLE, BATCH_SIZE);
            var output = scratch.allocate(ValueLayout.JAVA_DOUBLE, BATCH_SIZE);
            long count = 0;
            while (count < paths) {
                int length = (int) Math.min(BATCH_SIZE, paths - count);
                for (int i = 0; i < length; i++) normals.setAtIndex(ValueLayout.JAVA_DOUBLE, i, random.nextGaussian());
                library.discountedPayoffs(normals, length, inputs.spot(), inputs.strike(), drift,
                        diffusion, discount, type == ScalarMonteCarlo.Type.CALL, output);
                for (int i = 0; i < length; i++) {
                    double payoff = output.getAtIndex(ValueLayout.JAVA_DOUBLE, i);
                    double delta = payoff - mean;
                    mean += delta / (count + i + 1.0);
                    m2 += delta * (payoff - mean);
                }
                count += length;
            }
        }
        return new MonteCarloResult(mean, Math.sqrt(Math.max(0, m2 / (paths - 1.0)) / paths), paths, seed);
    }
}
