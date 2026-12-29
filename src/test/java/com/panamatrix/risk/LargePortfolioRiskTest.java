package com.panamatrix.risk;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.portfolio.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LargePortfolioRiskTest {
    @Test void tenThousandPositionsAgreeAcrossPricingModes() throws Exception {
        var option = Instrument.option("C", "A-C", new OptionContract("A", OptionContract.Kind.CALL, 100, .5, .04, .22, 100));
        var equity = Instrument.equity("A");
        var positions = new ArrayList<PortfolioPosition>();
        for (int i = 0; i < 10_000; i++) positions.add(new PortfolioPosition(i % 2 == 0 ? option : equity,
                1 + i % 3, 5, i % 4 == 0 ? PortfolioPosition.Direction.SHORT : PortfolioPosition.Direction.LONG));
        var portfolio = new Portfolio("large", positions);
        var market = new MarketSnapshot(Map.of("A", 100.0));
        var history = new ArrayList<Map<String, Double>>();
        for (int i = 0; i < 33; i++) history.add(Map.of("A", (i - 16) * .002));
        var settings = new RiskSettings(1, Confidence.P95, 16);
        var engine = new PortfolioRiskEngine();
        var scalar = engine.historical(portfolio, market, history, settings, PortfolioRiskEngine.PricingMode.SCALAR, null);
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            var parallel = engine.historical(portfolio, market, history, settings, PortfolioRiskEngine.PricingMode.VECTOR, pool);
            assertArrayEquals(scalar.distribution().sortedLosses(), parallel.distribution().sortedLosses(), 1e-7);
        }
    }
}
