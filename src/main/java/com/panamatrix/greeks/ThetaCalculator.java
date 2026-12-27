package com.panamatrix.greeks;

import com.panamatrix.pricing.NormalDistribution;

public final class ThetaCalculator {
    private ThetaCalculator() {}
    private static double common(double s, double t, double v, double d1) {
        return -s * NormalDistribution.pdf(d1) * v / (2 * Math.sqrt(t));
    }
    public static double call(double s, double discountedStrike, double t, double r, double v, double d1, double d2) {
        return common(s, t, v, d1) - r * discountedStrike * NormalDistribution.cdf(d2);
    }
    public static double put(double s, double discountedStrike, double t, double r, double v, double d1, double d2) {
        return common(s, t, v, d1) + r * discountedStrike * NormalDistribution.cdf(-d2);
    }
}
