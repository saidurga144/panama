package com.panamatrix.risk;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.portfolio.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScenarioEngineTest {
    private final Portfolio portfolio = new Portfolio("stock", List.of(
            new PortfolioPosition(Instrument.equity("A"), 10, 90, PortfolioPosition.Direction.LONG)));
    private final MarketSnapshot market = new MarketSnapshot(Map.of("A", 100.0));

    @Test void stressResultsMatchManualValuesAndParallelOrder() throws Exception {
        var runner = new StressTestRunner();
        var sequential = runner.run(portfolio, market, null);
        assertEquals(8, sequential.size());
        assertEquals(-50, sequential.getFirst().pnl(), 1e-10);
        assertEquals(-200, sequential.get(2).pnl(), 1e-10);
        assertEquals(50, sequential.get(3).pnl(), 1e-10);
        assertEquals(0, sequential.get(4).pnl(), 1e-10);
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            assertEquals(sequential, runner.run(portfolio, market, pool));
        }
        var override = new Scenario("custom", -.2, Map.of("A", .1), 0, 0);
        assertEquals(100, new ScenarioEngine().analyze(portfolio, market, List.of(override), null).getFirst().pnl(), 1e-10);
    }

    @Test void validatesShockUnits() {
        assertThrows(IllegalArgumentException.class, () -> Scenario.market("bad", -1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Scenario.market("bad", 0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> Scenario.market("bad", 0, 0, Double.NaN));
    }
}
