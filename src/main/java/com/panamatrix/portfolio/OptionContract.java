package com.panamatrix.portfolio;

/** European option terms. Rates are continuously compounded and volatility is annualized. */
public record OptionContract(String underlying, Kind kind, double strike, double yearsToMaturity,
        double rate, double volatility, double multiplier) {
    public enum Kind { CALL, PUT }
    public OptionContract {
        underlying = Instrument.requireText(underlying, "underlying");
        if (kind == null || !positive(strike) || !positive(yearsToMaturity) || !Double.isFinite(rate)
                || !positive(volatility) || !positive(multiplier))
            throw new IllegalArgumentException("Invalid option terms");
    }
    static boolean positive(double value) { return Double.isFinite(value) && value > 0; }
}
