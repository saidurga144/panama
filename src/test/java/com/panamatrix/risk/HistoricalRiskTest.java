package com.panamatrix.risk;

import com.panamatrix.portfolio.*;
import com.panamatrix.marketdata.BatchProcessor;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HistoricalRiskTest {
    private final Portfolio stock = new Portfolio("stock", List.of(new PortfolioPosition(
            Instrument.equity("A"), 1, 100, PortfolioPosition.Direction.LONG)));
    private final MarketSnapshot market = new MarketSnapshot(Map.of("A", 100.0));

    @Test void empiricalQuantilesAndFractionalTailAreIndependentReferences() throws Exception {
        var scenarios = new ArrayList<Map<String, Double>>();
        for (int loss = 1; loss <= 100; loss++) scenarios.add(Map.of("A", -loss / 100.0));
        // A -100% return is outside this positive-price model.
        scenarios.removeLast();
        var result = new PortfolioRiskEngine().historical(stock, market, scenarios, new RiskSettings(1, Confidence.P95, 13),
                PortfolioRiskEngine.PricingMode.SCALAR, null);
        assertEquals(95, result.statistics().valueAtRisk(), 1e-12);
        assertEquals((99 + 98 + 97 + 96 + .95 * 95) / 4.95, result.statistics().expectedShortfall(), 1e-12);
        var losses = new double[100];
        for (int i = 0; i < losses.length; i++) losses[i] = i + 1;
        var distribution = new LossDistribution(losses);
        assertEquals(95, distribution.measure(Confidence.P95).valueAtRisk());
        assertEquals(98, distribution.measure(Confidence.P95).expectedShortfall(), 1e-12);
        assertEquals(99, distribution.measure(Confidence.P99).valueAtRisk());
        assertEquals(100, distribution.measure(Confidence.P99).expectedShortfall(), 1e-12);
        assertEquals(89.0 / 3, new LossDistribution(java.util.stream.IntStream.rangeClosed(1, 30).asDoubleStream().toArray())
                .measure(Confidence.P95).expectedShortfall(), 1e-12);
        losses[99] = -999;
        assertEquals(100, distribution.sortedLosses()[99]);
    }

    @Test void fullRevaluationAndParallelVectorAgree() throws Exception {
        var option = Instrument.option("C", "C", new OptionContract("A", OptionContract.Kind.CALL, 100, 1, .05, .2, 100));
        var portfolio = new Portfolio("mixed", List.of(stock.positions().getFirst(),
                new PortfolioPosition(option, 1, 10, PortfolioPosition.Direction.SHORT)));
        var scenarios = new ArrayList<Map<String, Double>>();
        for (int i = 0; i < 131; i++) scenarios.add(Map.of("A", (i - 65) * .001));
        var settings = new RiskSettings(252, Confidence.P99, 17);
        var engine = new PortfolioRiskEngine();
        var scalar = engine.historical(portfolio, market, scenarios, settings, PortfolioRiskEngine.PricingMode.SCALAR, null);
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            var vector = engine.historical(portfolio, market, scenarios, settings, PortfolioRiskEngine.PricingMode.VECTOR, pool);
            assertArrayEquals(scalar.distribution().sortedLosses(), vector.distribution().sortedLosses(), 1e-9);
            assertEquals(scalar.statistics().expectedShortfall(), vector.statistics().expectedShortfall(), 1e-9);
        }
        // At expiry, the call is its intrinsic value and the stock is marked at the shocked spot.
        var up = engine.historical(portfolio, market, List.of(Map.of("A", .1)), settings,
                PortfolioRiskEngine.PricingMode.SCALAR, null);
        assertEquals(up.baseValue() - (110 - 1000), up.statistics().valueAtRisk(), 1e-10);
    }

    @Test void rejectsMissingOrInvalidReturns() {
        var engine = new PortfolioRiskEngine();
        var settings = new RiskSettings(1, Confidence.P95, 2);
        for (var scenario : List.of(Map.<String, Double>of(), Map.of("A", -1.0), Map.of("A", Double.NaN))) {
            assertThrows(IllegalArgumentException.class, () -> engine.historical(stock, market, List.of(scenario),
                    settings, PortfolioRiskEngine.PricingMode.SCALAR, null));
        }
        assertThrows(IllegalArgumentException.class, () -> new LossDistribution(new double[]{Double.NaN}));
    }

    @Test void rejectsHorizonsBeyondOptionExpiry() {
        var option = Instrument.option("C", "C", new OptionContract("A", OptionContract.Kind.CALL, 100, .5, .05, .2, 100));
        var p = new Portfolio("expiry", List.of(new PortfolioPosition(option, 1, 5, PortfolioPosition.Direction.LONG)));
        assertThrows(IllegalArgumentException.class, () -> new PortfolioRiskEngine().historical(p, market,
                List.of(Map.of("A", 0.0)), new RiskSettings(252, Confidence.P95, 1),
                PortfolioRiskEngine.PricingMode.VECTOR, null));
        assertThrows(IllegalArgumentException.class, () -> PortfolioManager.valueAt(p.positions().getFirst(), 100, 0, 0, 1));
    }
}
