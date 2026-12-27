package com.panamatrix.greeks;

/** Vega is per 1.00 volatility, theta per year. Undefined derivatives at kinks are NaN. */
public record GreeksResult(double callDelta, double putDelta, double callVega, double putVega,
                           double callTheta, double putTheta, double gamma, double callRho, double putRho) {
    public double callVegaPerPercentagePoint() { return callVega / 100; }
    public double putVegaPerPercentagePoint() { return putVega / 100; }
    public double callThetaPerDay() { return callTheta / 365; }
    public double putThetaPerDay() { return putTheta / 365; }
}
