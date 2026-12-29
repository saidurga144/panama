package com.panamatrix.risk;

import java.util.Map;

/** Instantaneous shocks. Spot and volatility shifts are relative, and rateShift is additive. */
public record Scenario(String name, double spotReturn, Map<String, Double> spotOverrides,
        double relativeVolatilityShift, double rateShift) {
    public Scenario {
        if (name == null || name.isBlank() || !validRelative(spotReturn) || !validRelative(relativeVolatilityShift)
                || !Double.isFinite(rateShift) || spotOverrides == null) throw new IllegalArgumentException("Invalid scenario");
        spotOverrides.forEach((symbol, shift) -> {
            if (symbol == null || symbol.isBlank() || shift == null || !validRelative(shift))
                throw new IllegalArgumentException("Invalid spot override");
        });
        spotOverrides = Map.copyOf(spotOverrides);
    }
    public static Scenario market(String name, double spotReturn, double volatilityShift, double rateShift) {
        return new Scenario(name, spotReturn, Map.of(), volatilityShift, rateShift);
    }
    public double returnFor(String symbol) { return spotOverrides.getOrDefault(symbol, spotReturn); }
    private static boolean validRelative(double value) { return Double.isFinite(value) && value > -1; }
}
