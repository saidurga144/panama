package com.panamatrix.risk;

/** Horizons use trading days, with 252 trading days per year. */
public record RiskSettings(int horizonDays, Confidence confidence, int batchSize) {
    public RiskSettings {
        if (horizonDays <= 0 || confidence == null || batchSize <= 0)
            throw new IllegalArgumentException("Invalid risk settings");
    }
    public double horizonYears() { return horizonDays / 252.0; }
}
