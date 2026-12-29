package com.panamatrix.risk;

/** Correlated lognormal underlying returns with a common annual volatility and pairwise correlation. */
public record MonteCarloRiskConfig(int scenarios, long seed, double annualDrift,
        double annualVolatility, double correlation, RiskSettings settings) {
    public MonteCarloRiskConfig {
        if (scenarios < 2 || !Double.isFinite(annualDrift) || !Double.isFinite(annualVolatility)
                || annualVolatility < 0 || !Double.isFinite(correlation) || correlation < 0 || correlation > 1
                || settings == null) throw new IllegalArgumentException("Invalid Monte Carlo risk configuration");
    }
}
