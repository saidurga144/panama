package com.panamatrix.pricing;

/** Inputs for a European option under the no-dividend Black-Scholes model. */
public record OptionInputs(
        double spot,
        double strike,
        double yearsToMaturity,
        double riskFreeRate,
        double volatility) {

    public OptionInputs {
        requireFinite("spot", spot);
        requireFinite("strike", strike);
        requireFinite("yearsToMaturity", yearsToMaturity);
        requireFinite("riskFreeRate", riskFreeRate);
        requireFinite("volatility", volatility);

        if (spot <= 0.0) {
            throw new IllegalArgumentException("spot must be greater than zero");
        }
        if (strike <= 0.0) {
            throw new IllegalArgumentException("strike must be greater than zero");
        }
        if (yearsToMaturity <= 0.0) {
            throw new IllegalArgumentException("yearsToMaturity must be greater than zero");
        }
        if (volatility <= 0.0) {
            throw new IllegalArgumentException("volatility must be greater than zero");
        }
    }

    private static void requireFinite(String name, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite");
        }
    }
}
