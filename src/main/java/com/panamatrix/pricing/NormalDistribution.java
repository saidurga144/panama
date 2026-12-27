package com.panamatrix.pricing;

/** Standard normal density and a symmetric CDF approximation (absolute error about 7.5e-8). */
public final class NormalDistribution {
    private static final double INV_SQRT_TWO_PI = 1.0 / Math.sqrt(2.0 * Math.PI);
    private NormalDistribution() {}

    public static double pdf(double x) { return Math.exp(-0.5 * x * x) * INV_SQRT_TWO_PI; }

    public static double cdf(double x) {
        double a = Math.abs(x);
        double t = 1.0 / (1.0 + 0.2316419 * a);
        double p = t * (0.319381530 + t * (-0.356563782
                + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
        double tail = pdf(a) * p;
        return x >= 0 ? 1.0 - tail : tail;
    }
}
