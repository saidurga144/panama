package com.panamatrix.simulation;

import com.panamatrix.pricing.OptionInputs;
import jdk.incubator.vector.DoubleVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;
import java.util.SplittableRandom;

/** Vectorizes terminal prices and payoffs while retaining the scalar random stream. */
public final class VectorMonteCarlo {
    private static final VectorSpecies<Double> SPECIES = DoubleVector.SPECIES_PREFERRED;
    private static final int BATCH_SIZE = 4096;

    public static int laneCount() { return SPECIES.length(); }
    public static long scratchBytes() { return (long) BATCH_SIZE * Double.BYTES; }

    public MonteCarloResult simulate(OptionInputs inputs, ScalarMonteCarlo.Type type, long paths, long seed) {
        if (inputs == null || type == null) throw new IllegalArgumentException("inputs and type are required");
        if (paths < 2) throw new IllegalArgumentException("paths must be at least two");
        double t = inputs.yearsToMaturity();
        double sigma = inputs.volatility();
        double drift = (inputs.riskFreeRate() - 0.5 * sigma * sigma) * t;
        double diffusion = sigma * Math.sqrt(t);
        double discount = Math.exp(-inputs.riskFreeRate() * t);
        SplittableRandom random = new SplittableRandom(seed);
        double[] payoffs = new double[BATCH_SIZE];
        long count = 0;
        double mean = 0.0;
        double m2 = 0.0;

        while (count < paths) {
            int length = (int) Math.min(BATCH_SIZE, paths - count);
            for (int i = 0; i < length; i++) payoffs[i] = random.nextGaussian();
            int bound = SPECIES.loopBound(length);
            int i = 0;
            for (; i < bound; i += SPECIES.length()) {
                DoubleVector z = DoubleVector.fromArray(SPECIES, payoffs, i);
                DoubleVector terminal = z.mul(diffusion).add(drift)
                        .lanewise(VectorOperators.EXP).mul(inputs.spot());
                DoubleVector intrinsic = type == ScalarMonteCarlo.Type.CALL
                        ? terminal.sub(inputs.strike())
                        : terminal.neg().add(inputs.strike());
                intrinsic.max(0.0).mul(discount).intoArray(payoffs, i);
            }
            for (; i < length; i++) {
                double terminal = inputs.spot() * Math.exp(drift + diffusion * payoffs[i]);
                payoffs[i] = discount * Math.max(type == ScalarMonteCarlo.Type.CALL
                        ? terminal - inputs.strike() : inputs.strike() - terminal, 0.0);
            }

            // Center each batch before summing squared deviations to limit cancellation.
            double sum = 0.0;
            DoubleVector sums = DoubleVector.zero(SPECIES);
            i = 0;
            for (; i < bound; i += SPECIES.length())
                sums = sums.add(DoubleVector.fromArray(SPECIES, payoffs, i));
            sum = sums.reduceLanes(VectorOperators.ADD);
            for (; i < length; i++) sum += payoffs[i];
            double batchMean = sum / length;
            DoubleVector squares = DoubleVector.zero(SPECIES);
            i = 0;
            for (; i < bound; i += SPECIES.length()) {
                DoubleVector delta = DoubleVector.fromArray(SPECIES, payoffs, i).sub(batchMean);
                squares = squares.add(delta.mul(delta));
            }
            double batchM2 = squares.reduceLanes(VectorOperators.ADD);
            for (; i < length; i++) {
                double delta = payoffs[i] - batchMean;
                batchM2 += delta * delta;
            }
            if (!Double.isFinite(batchMean) || !Double.isFinite(batchM2))
                throw new ArithmeticException("Non-finite simulated payoff or variance");
            double delta = batchMean - mean;
            long nextCount = count + length;
            m2 += batchM2 + delta * delta * ((double) count * length / nextCount);
            mean += delta * ((double) length / nextCount);
            count = nextCount;
        }
        return new MonteCarloResult(mean, Math.sqrt(Math.max(0.0, m2 / (paths - 1.0)) / paths), paths, seed);
    }
}
