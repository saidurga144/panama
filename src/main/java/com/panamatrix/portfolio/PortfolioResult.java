package com.panamatrix.portfolio;

import java.util.List;

/** Values are signed in portfolio currency. Greeks use signed contract units. */
public record PortfolioResult(String portfolioId, List<PositionValue> positions, double equityValue,
        double optionValue, double marketValue, double unrealizedPnl, double delta, double vega, double theta) {
    public PortfolioResult { positions = List.copyOf(positions); }
    public record PositionValue(PortfolioPosition position, double marketPrice, double marketValue,
            double unrealizedPnl, double delta, double vega, double theta) {}
}
