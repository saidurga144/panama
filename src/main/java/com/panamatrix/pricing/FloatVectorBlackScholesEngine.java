package com.panamatrix.pricing;

import jdk.incubator.vector.*;

/** Optional single-precision SIMD kernel. The double kernel remains the default. */
public final class FloatVectorBlackScholesEngine {
    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_PREFERRED.vectorBitSize() >= 256
            ? FloatVector.SPECIES_256 : FloatVector.SPECIES_PREFERRED;
    private static final float INV_SQRT_TWO_PI = (float) (1 / Math.sqrt(2 * Math.PI));
    private FloatVectorBlackScholesEngine() {}

    /** Reusable scratch storage. A workspace must have one owner at a time. */
    public static final class Workspace {
        private final float[] spots, lanes = new float[SPECIES.length()];
        public Workspace(int capacity) {
            if (capacity < 1) throw new IllegalArgumentException("Invalid workspace capacity");
            spots = new float[capacity];
        }
        public int capacity() { return spots.length; }
    }

    public static int laneCount() { return SPECIES.length(); }
    public static int vectorBitSize() { return SPECIES.vectorBitSize(); }

    /**
     * Prices and calculates Greeks into reusable double output arrays. Returns true when float SIMD
     * lanes were used. Extreme or degenerate inputs use the double kernel for the complete batch.
     */
    public static boolean price(double[] spots, int length, double strike, double years, double rate,
            double volatility, BatchPricingResult out, Workspace workspace) {
        return calculate(spots, length, strike, years, rate, volatility, out, workspace, true, true);
    }
    public static boolean pricesOnly(double[] spots, int length, double strike, double years, double rate,
            double volatility, BatchPricingResult out, Workspace workspace) {
        return calculate(spots, length, strike, years, rate, volatility, out, workspace, true, false);
    }
    public static boolean greeksOnly(double[] spots, int length, double strike, double years, double rate,
            double volatility, BatchPricingResult out, Workspace workspace) {
        return calculate(spots, length, strike, years, rate, volatility, out, workspace, false, true);
    }
    private static boolean calculate(double[] spots, int length, double strike, double years, double rate,
            double volatility, BatchPricingResult out, Workspace workspace, boolean prices, boolean greeks) {
        if (spots == null || out == null || workspace == null || length < 0 || length > spots.length
                || length > out.capacity() || length > workspace.capacity())
            throw new IllegalArgumentException("Invalid float vector batch");
        var terms = BlackScholesEngine.price(1, strike, years, rate, volatility);
        double totalVolatility = volatility * Math.sqrt(Math.max(0, years));
        boolean supported = length >= SPECIES.length() && strike >= .01 && strike <= 10_000
                && years >= .001 && years <= 30 && volatility >= .005 && volatility <= 3
                && totalVolatility >= .05 && totalVolatility <= 3 && Math.abs(rate) <= .25;
        for (int i = 0; supported && i < length; i++) {
            double s = spots[i];
            supported = Double.isFinite(s) && s >= .01 && s <= 10_000 && Math.abs(Math.log(s) - Math.log(strike)) <= 4;
            if (supported) workspace.spots[i] = (float) s;
        }
        if (!supported) {
            if (prices && greeks) VectorBlackScholesEngine.price(spots, length, strike, years, rate, volatility, out);
            else if (prices) VectorBlackScholesEngine.pricesOnly(spots, length, strike, years, rate, volatility, out);
            else VectorBlackScholesEngine.greeksOnly(spots, length, strike, years, rate, volatility, out);
            return false;
        }
        float sqrtT = (float) Math.sqrt(years), scale = (float) (volatility * Math.sqrt(years));
        float drift = (float) ((rate + .5 * volatility * volatility) * years);
        float logStrike = (float) Math.log(strike), kd = (float) (strike * terms.discountFactor());
        float thetaRate = (float) (rate * strike * terms.discountFactor());
        int bound = SPECIES.loopBound(length), i = 0;
        for (; i < bound; i += SPECIES.length()) {
            var s = FloatVector.fromArray(SPECIES, workspace.spots, i);
            var d1 = s.lanewise(VectorOperators.LOG).sub(logStrike).add(drift).div(scale);
            var d2 = d1.sub(scale);
            var n1 = cdf(d1); var n2 = cdf(d2); var minusN2 = cdf(d2.neg());
            var density = greeks ? pdf(d1) : null;
            if (prices) {
                store(s.mul(n1).sub(n2.mul(kd)).max(0), workspace.lanes, out.callPrice, i);
                store(minusN2.mul(kd).sub(s.mul(cdf(d1.neg()))).max(0), workspace.lanes, out.putPrice, i);
            }
            if (greeks) {
                store(n1, workspace.lanes, out.callDelta, i);
                store(n1.sub(1), workspace.lanes, out.putDelta, i);
                store(density.div(s.mul(scale)), workspace.lanes, out.gamma, i);
                store(s.mul(sqrtT).mul(density), workspace.lanes, out.vega, i);
                var common = s.mul(density).mul((float) (-volatility / (2 * Math.sqrt(years))));
                store(common.sub(n2.mul(thetaRate)), workspace.lanes, out.callTheta, i);
                store(common.add(minusN2.mul(thetaRate)), workspace.lanes, out.putTheta, i);
            }
        }
        for (; i < length; i++) {
            var p = BlackScholesEngine.price(spots[i], strike, years, rate, volatility);
            if (prices) { out.callPrice[i] = p.callPrice(); out.putPrice[i] = p.putPrice(); }
            if (greeks) {
                var g = com.panamatrix.greeks.GreeksEngine.calculate(spots[i], strike, years, rate, volatility, p);
                out.callDelta[i] = g.callDelta(); out.putDelta[i] = g.putDelta(); out.gamma[i] = g.gamma();
                out.vega[i] = g.callVega(); out.callTheta[i] = g.callTheta(); out.putTheta[i] = g.putTheta();
            }
        }
        return true;
    }

    private static void store(FloatVector vector, float[] scratch, double[] output, int offset) {
        vector.intoArray(scratch, 0);
        for (int j = 0; j < SPECIES.length(); j++) output[offset + j] = scratch[j];
    }
    private static FloatVector pdf(FloatVector x) {
        return x.mul(x).mul(-.5f).lanewise(VectorOperators.EXP).mul(INV_SQRT_TWO_PI);
    }
    private static FloatVector cdf(FloatVector x) {
        var a = x.abs();
        var t = FloatVector.broadcast(SPECIES, 1f).div(a.mul(.2316419f).add(1f));
        var p = t.mul(t.mul(t.mul(t.mul(t.mul(1.330274429f).add(-1.821255978f))
                .add(1.781477937f)).add(-.356563782f)).add(.319381530f));
        var tail = pdf(a).mul(p);
        return tail.blend(tail.neg().add(1f), x.compare(VectorOperators.GE, 0f));
    }
}
