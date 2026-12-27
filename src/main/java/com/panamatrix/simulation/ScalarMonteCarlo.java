package com.panamatrix.simulation;

import com.panamatrix.pricing.OptionInputs;
import java.util.SplittableRandom;

/** Exact terminal sampling of risk-neutral geometric Brownian motion, without path arrays. */
public final class ScalarMonteCarlo {
    public enum Type { CALL, PUT }

    public MonteCarloResult simulate(OptionInputs inputs, Type type, long paths, long seed) {
        if (inputs == null || type == null) throw new IllegalArgumentException("inputs and type are required");
        if (paths < 2) throw new IllegalArgumentException("paths must be at least two");
        double t = inputs.yearsToMaturity();
        double sigma = inputs.volatility();
        double drift = (inputs.riskFreeRate() - 0.5 * sigma * sigma) * t;
        double diffusion = sigma * Math.sqrt(t);
        double discount = Math.exp(-inputs.riskFreeRate() * t);
        SplittableRandom random = new SplittableRandom(seed);
        double mean = 0.0;
        double m2 = 0.0;
        for (long i = 0; i < paths; i++) {
            double terminal = inputs.spot() * Math.exp(drift + diffusion * random.nextGaussian());
            double payoff = discount * Math.max(type == Type.CALL
                    ? terminal - inputs.strike() : inputs.strike() - terminal, 0.0);
            if (!Double.isFinite(payoff)) throw new ArithmeticException("Non-finite simulated payoff");
            // Welford's online variance avoids storing every payoff.
            double delta = payoff - mean;
            mean += delta / (i + 1.0);
            m2 += delta * (payoff - mean);
        }
        return new MonteCarloResult(mean, Math.sqrt(Math.max(0.0, m2 / (paths - 1.0)) / paths), paths, seed);
    }
}
