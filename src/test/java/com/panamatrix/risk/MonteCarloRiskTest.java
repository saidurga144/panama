package com.panamatrix.risk;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.portfolio.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MonteCarloRiskTest {
    private final Portfolio portfolio = new Portfolio("risk", List.of(new PortfolioPosition(
            Instrument.equity("A"), 1, 100, PortfolioPosition.Direction.LONG)));
    private final MarketSnapshot market = new MarketSnapshot(Map.of("A", 100.0));
    private final PortfolioRiskEngine engine = new PortfolioRiskEngine();

    @Test void matchesLognormalQuantileAndIsReproducibleAcrossWorkersAndBatches() throws Exception {
        var config = new MonteCarloRiskConfig(50_000, 42, 0, .2, .3, new RiskSettings(1, Confidence.P95, 257));
        var scalar = engine.monteCarlo(portfolio, market, config, PortfolioRiskEngine.PricingMode.SCALAR, null);
        double dt = 1.0 / 252;
        double expected = 100 * (1 - Math.exp(-.5 * .2 * .2 * dt - .2 * Math.sqrt(dt) * 1.644853626951));
        assertEquals(expected, scalar.statistics().valueAtRisk(), .12);
        assertTrue(scalar.statistics().expectedShortfall() > scalar.statistics().valueAtRisk());
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            var otherBatch = new MonteCarloRiskConfig(50_000, 42, 0, .2, .3, new RiskSettings(1, Confidence.P95, 1000));
            var parallel = engine.monteCarlo(portfolio, market, otherBatch, PortfolioRiskEngine.PricingMode.VECTOR, pool);
            assertArrayEquals(scalar.distribution().sortedLosses(), parallel.distribution().sortedLosses(), 0);
        }
    }

    @Test void zeroVolatilityAndInvalidConfigurations() throws Exception {
        var config = new MonteCarloRiskConfig(10, 5, Math.log(1.1) * 252, 0, 1, new RiskSettings(1, Confidence.P99, 3));
        var result = engine.monteCarlo(portfolio, market, config, PortfolioRiskEngine.PricingMode.SCALAR, null);
        assertEquals(-10, result.statistics().valueAtRisk(), 1e-12);
        assertEquals(-10, result.statistics().expectedShortfall(), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> new MonteCarloRiskConfig(10, 0, 0, .2, 1.1, config.settings()));
        assertThrows(IllegalArgumentException.class, () -> new MonteCarloRiskConfig(1, 0, 0, .2, 0, config.settings()));
    }

    @Test void perfectlyCorrelatedEqualAndOppositePositionsCancel() throws Exception {
        var hedged = new Portfolio("hedged", List.of(
                new PortfolioPosition(Instrument.equity("A"), 10, 100, PortfolioPosition.Direction.LONG),
                new PortfolioPosition(Instrument.equity("B"), 10, 100, PortfolioPosition.Direction.SHORT)));
        var marks = new MarketSnapshot(Map.of("A", 100.0, "B", 100.0));
        var config = new MonteCarloRiskConfig(1000, 7, 0, .2, 1, new RiskSettings(1, Confidence.P99, 64));
        var result = engine.monteCarlo(hedged, marks, config, PortfolioRiskEngine.PricingMode.VECTOR, null);
        for (double loss : result.distribution().sortedLosses()) assertEquals(0, loss, 1e-12);
    }
}
