package com.panamatrix.pricing;

/** European options without dividends. Time is in years and rates are continuously compounded. */
public final class BlackScholesEngine {
    private BlackScholesEngine() {}

    public static BlackScholesResult price(double spot, double strike, double years, double rate, double volatility) {
        validate(spot, strike, years, rate, volatility);
        years = Math.max(0, years);
        double discount = Math.exp(-rate * years);
        double discountedStrike = strike * discount;
        if (!Double.isFinite(discountedStrike) || !Double.isFinite(discount))
            throw new ArithmeticException("Discount calculation overflow");
        if (years == 0 || volatility == 0) {
            return new BlackScholesResult(Math.max(spot - discountedStrike, 0),
                    Math.max(discountedStrike - spot, 0), discount, Double.NaN, Double.NaN);
        }
        double scale = volatility * Math.sqrt(years);
        double d1 = (Math.log(spot) - Math.log(strike) + (rate + 0.5 * volatility * volatility) * years) / scale;
        double d2 = d1 - scale;
        if (!Double.isFinite(d1) || !Double.isFinite(d2) || scale == 0)
            throw new ArithmeticException("Non-finite Black-Scholes terms");
        double call = spot * NormalDistribution.cdf(d1) - discountedStrike * NormalDistribution.cdf(d2);
        double put = discountedStrike * NormalDistribution.cdf(-d2) - spot * NormalDistribution.cdf(-d1);
        return new BlackScholesResult(Math.max(0, call), Math.max(0, put), discount, d1, d2);
    }

    private static void validate(double s, double k, double t, double r, double v) {
        if (!Double.isFinite(s) || !Double.isFinite(k) || !Double.isFinite(t)
                || !Double.isFinite(r) || !Double.isFinite(v) || s <= 0 || k <= 0 || v < 0)
            throw new IllegalArgumentException("Spot and strike must be positive, volatility non-negative, and all inputs finite");
    }
}
