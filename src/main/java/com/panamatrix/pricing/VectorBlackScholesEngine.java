package com.panamatrix.pricing;

import com.panamatrix.greeks.GreeksEngine;
import jdk.incubator.vector.DoubleVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

/** SIMD pricing and Greeks for varying spots with common option terms. */
public final class VectorBlackScholesEngine {
    private static final VectorSpecies<Double> SPECIES = DoubleVector.SPECIES_PREFERRED;
    private static final double INV_SQRT_TWO_PI = 1 / Math.sqrt(2 * Math.PI);
    private VectorBlackScholesEngine() {}

    public static int laneCount() { return SPECIES.length(); }

    public static void price(double[] spots, int length, double strike, double years,
                             double rate, double volatility, BatchPricingResult out) {
        calculate(spots, 0, length, strike, years, rate, volatility, out, true, true);
    }

    /** Reads and writes the same disjoint index range, suitable for parallel batches. */
    public static void priceRange(double[] spots, int offset, int length, double strike, double years,
                                  double rate, double volatility, BatchPricingResult out) {
        calculate(spots, offset, length, strike, years, rate, volatility, out, true, true);
    }

    public static void pricesOnly(double[] spots, int length, double strike, double years,
                                  double rate, double volatility, BatchPricingResult out) {
        calculate(spots, 0, length, strike, years, rate, volatility, out, true, false);
    }

    public static void greeksOnly(double[] spots, int length, double strike, double years,
                                  double rate, double volatility, BatchPricingResult out) {
        calculate(spots, 0, length, strike, years, rate, volatility, out, false, true);
    }

    private static void calculate(double[] spots, int offset, int length, double strike, double years,
                                  double rate, double volatility, BatchPricingResult out,
                                  boolean prices, boolean greeks) {
        if (spots == null || out == null || offset < 0 || length < 0 || offset > spots.length
                || offset > out.capacity() || length > spots.length - offset || length > out.capacity() - offset)
            throw new IllegalArgumentException("Invalid batch length or output capacity");
        // Validate common terms using the scalar engine, including numerical overflow checks.
        var terms = BlackScholesEngine.price(1, strike, years, rate, volatility);
        for (int i = offset; i < offset + length; i++)
            if (!Double.isFinite(spots[i]) || spots[i] <= 0) throw new IllegalArgumentException("Invalid spot at " + i);
        int bound = offset + (years <= 0 || volatility == 0 ? 0 : SPECIES.loopBound(length));
        double scale = volatility * Math.sqrt(Math.max(0, years));
        double drift = (rate + 0.5 * volatility * volatility) * years;
        double logStrike = Math.log(strike), kd = strike * terms.discountFactor();
        double thetaRate = rate * kd;
        int i = offset;
        for (; i < bound; i += SPECIES.length()) {
            DoubleVector s = DoubleVector.fromArray(SPECIES, spots, i);
            DoubleVector d1 = s.lanewise(VectorOperators.LOG).sub(logStrike).add(drift).div(scale);
            DoubleVector d2 = d1.sub(scale);
            if (!d1.abs().compare(VectorOperators.LE, Double.MAX_VALUE).allTrue()
                    || !d2.abs().compare(VectorOperators.LE, Double.MAX_VALUE).allTrue())
                throw new ArithmeticException("Non-finite Black-Scholes terms");
            DoubleVector n1 = cdf(d1), n2 = cdf(d2);
            DoubleVector minusN2 = cdf(d2.neg());
            if (prices) {
                s.mul(n1).sub(n2.mul(kd)).max(0).intoArray(out.callPrice, i);
                minusN2.mul(kd).sub(s.mul(cdf(d1.neg()))).max(0).intoArray(out.putPrice, i);
            }
            if (greeks) {
                DoubleVector density = pdf(d1);
                n1.intoArray(out.callDelta, i);
                n1.sub(1).intoArray(out.putDelta, i);
                density.div(s.mul(scale)).intoArray(out.gamma, i);
                s.mul(Math.sqrt(years)).mul(density).intoArray(out.vega, i);
                DoubleVector common = s.mul(density).mul(-volatility / (2 * Math.sqrt(years)));
                common.sub(n2.mul(thetaRate)).intoArray(out.callTheta, i);
                common.add(minusN2.mul(thetaRate)).intoArray(out.putTheta, i);
            }
        }
        for (; i < offset + length; i++) {
            var p = BlackScholesEngine.price(spots[i], strike, years, rate, volatility);
            if (prices) { out.callPrice[i] = p.callPrice(); out.putPrice[i] = p.putPrice(); }
            if (greeks) {
                var g = GreeksEngine.calculate(spots[i], strike, years, rate, volatility, p);
                out.callDelta[i] = g.callDelta(); out.putDelta[i] = g.putDelta(); out.gamma[i] = g.gamma(); out.vega[i] = g.callVega();
                out.callTheta[i] = g.callTheta(); out.putTheta[i] = g.putTheta();
            }
        }
    }

    private static DoubleVector pdf(DoubleVector x) {
        return x.mul(x).mul(-0.5).lanewise(VectorOperators.EXP).mul(INV_SQRT_TWO_PI);
    }

    /** Same polynomial as NormalDistribution.cdf, evaluated lane-wise. */
    private static DoubleVector cdf(DoubleVector x) {
        DoubleVector a = x.abs();
        DoubleVector t = DoubleVector.broadcast(SPECIES, 1).div(a.mul(.2316419).add(1));
        DoubleVector p = t.mul(t.mul(t.mul(t.mul(t.mul(1.330274429).add(-1.821255978))
                .add(1.781477937)).add(-.356563782)).add(.319381530));
        DoubleVector tail = pdf(a).mul(p);
        return tail.blend(tail.neg().add(1), x.compare(VectorOperators.GE, 0));
    }
}
