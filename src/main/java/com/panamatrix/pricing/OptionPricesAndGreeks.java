package com.panamatrix.pricing;

/** Prices and sensitivities for both European option types. */
public record OptionPricesAndGreeks(
        double callPrice,
        double putPrice,
        double callDelta,
        double putDelta,
        double gamma,
        double vega,
        double callTheta,
        double putTheta,
        double callRho,
        double putRho) {
}
