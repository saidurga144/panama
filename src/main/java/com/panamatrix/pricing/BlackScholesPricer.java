package com.panamatrix.pricing;

/** Readable scalar Black-Scholes implementation for European options with no dividends. */
public final class BlackScholesPricer {
    private static final double SQRT_TWO_PI = Math.sqrt(2.0 * Math.PI);

    private BlackScholesPricer() {
    }

    public static OptionPricesAndGreeks price(OptionInputs inputs) {
        double s = inputs.spot();
        double k = inputs.strike();
        double t = inputs.yearsToMaturity();
        double r = inputs.riskFreeRate();
        double sigma = inputs.volatility();

        double sqrtT = Math.sqrt(t);
        double sigmaSqrtT = sigma * sqrtT;
        double d1 = (Math.log(s / k) + (r + 0.5 * sigma * sigma) * t) / sigmaSqrtT;
        double d2 = d1 - sigmaSqrtT;
        double discountedStrike = k * Math.exp(-r * t);

        double nD1 = normalCdf(d1);
        double nMinusD1 = normalCdf(-d1);
        double nD2 = normalCdf(d2);
        double nMinusD2 = normalCdf(-d2);
        double densityD1 = normalPdf(d1);

        double callPrice = s * nD1 - discountedStrike * nD2;
        double putPrice = discountedStrike * nMinusD2 - s * nMinusD1;
        double gamma = densityD1 / (s * sigmaSqrtT);
        double vega = s * densityD1 * sqrtT;
        double commonTheta = -s * densityD1 * sigma / (2.0 * sqrtT);
        double callTheta = commonTheta - r * discountedStrike * nD2;
        double putTheta = commonTheta + r * discountedStrike * nMinusD2;
        double callRho = k * t * Math.exp(-r * t) * nD2;
        double putRho = -k * t * Math.exp(-r * t) * nMinusD2;

        return new OptionPricesAndGreeks(
                callPrice,
                putPrice,
                nD1,
                nD1 - 1.0,
                gamma,
                vega,
                callTheta,
                putTheta,
                callRho,
                putRho);
    }

    private static double normalPdf(double x) {
        return Math.exp(-0.5 * x * x) / SQRT_TWO_PI;
    }

    /** Standard normal CDF approximation with absolute error below 7.5e-8. */
    private static double normalCdf(double x) {
        double absoluteX = Math.abs(x);
        double t = 1.0 / (1.0 + 0.2316419 * absoluteX);
        double polynomial = t * (0.319381530 + t * (-0.356563782
                + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
        double upperTail = normalPdf(absoluteX) * polynomial;
        return x >= 0.0 ? 1.0 - upperTail : upperTail;
    }
}
