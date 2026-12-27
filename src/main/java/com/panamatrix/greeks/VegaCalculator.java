package com.panamatrix.greeks;

import com.panamatrix.pricing.NormalDistribution;

public final class VegaCalculator {
    private VegaCalculator() {}
    public static double raw(double spot, double years, double d1) {
        return spot * Math.sqrt(years) * NormalDistribution.pdf(d1);
    }
    public static double perPercentagePoint(double spot, double years, double d1) {
        return raw(spot, years, d1) / 100;
    }
}
