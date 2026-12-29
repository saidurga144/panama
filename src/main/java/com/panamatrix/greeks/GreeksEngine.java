package com.panamatrix.greeks;

import com.panamatrix.pricing.*;

public final class GreeksEngine {
    private GreeksEngine() {}

    public static GreeksResult calculate(double s, double k, double t, double r, double v) {
        return calculate(s, k, t, r, v, BlackScholesEngine.price(s, k, t, r, v));
    }

    /** Uses a result produced for these same inputs. */
    public static GreeksResult calculate(double s, double k, double t, double r, double v, BlackScholesResult p) {
        t = Math.max(0, t);
        double kd = k * p.discountFactor();
        if (t == 0 || v == 0) {
            boolean atKink = s == kd;
            double callDelta = atKink ? Double.NaN : s > kd ? 1 : 0;
            double putDelta = atKink ? Double.NaN : s < kd ? -1 : 0;
            double vega = t == 0 ? 0 : atKink ? s * Math.sqrt(t) * NormalDistribution.pdf(0) : 0;
            double gamma = atKink ? Double.NaN : 0;
            double callTheta = t == 0 || atKink ? Double.NaN : s > kd ? -r * kd : 0;
            double putTheta = t == 0 || atKink ? Double.NaN : s < kd ? r * kd : 0;
            double callRho = t == 0 ? 0 : atKink ? Double.NaN : s > kd ? t * kd : 0;
            double putRho = t == 0 ? 0 : atKink ? Double.NaN : s < kd ? -t * kd : 0;
            return new GreeksResult(callDelta, putDelta, vega, vega, callTheta, putTheta, gamma, callRho, putRho);
        }
        double d1 = p.d1(), d2 = p.d2();
        double delta = DeltaCalculator.call(d1);
        double vega = VegaCalculator.raw(s, t, d1);
        return new GreeksResult(delta, delta - 1, vega, vega,
                ThetaCalculator.call(s, kd, t, r, v, d1, d2),
                ThetaCalculator.put(s, kd, t, r, v, d1, d2),
                NormalDistribution.pdf(d1) / (s * v * Math.sqrt(t)),
                t * kd * NormalDistribution.cdf(d2), -t * kd * NormalDistribution.cdf(-d2));
    }
}
