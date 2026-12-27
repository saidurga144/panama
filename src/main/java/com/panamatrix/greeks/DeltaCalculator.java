package com.panamatrix.greeks;

import com.panamatrix.pricing.NormalDistribution;

public final class DeltaCalculator {
    private DeltaCalculator() {}
    public static double call(double d1) { return NormalDistribution.cdf(d1); }
    public static double put(double d1) { return call(d1) - 1; }
}
