package com.panamatrix.risk;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.marketdata.RangeDispatcher;
import com.panamatrix.portfolio.*;
import java.util.*;

/** Reprices each independent instantaneous scenario, retaining input order. */
public final class ScenarioEngine {
    public List<StressTestResult> analyze(Portfolio portfolio, MarketSnapshot market, List<Scenario> scenarios,
            BatchProcessor pool) throws InterruptedException {
        PortfolioManager.validateMarket(portfolio, market);
        if (scenarios == null || scenarios.isEmpty()) throw new IllegalArgumentException("Scenarios are required");
        var inputs = List.copyOf(scenarios);
        double baseline = new PortfolioManager().value(portfolio, market).marketValue();
        var results = new StressTestResult[inputs.size()];
        RangeDispatcher.RangeTask task = (from, to, workspace) -> {
            for (int i = from; i < to; i++) {
                var scenario = inputs.get(i);
                double total = 0, correction = 0;
                for (var position : portfolio.positions()) {
                    String symbol = position.instrument().underlying();
                    double spot = market.requirePrice(symbol) * (1 + scenario.returnFor(symbol));
                    double value = PortfolioManager.valueAt(position, spot, scenario.relativeVolatilityShift(),
                            scenario.rateShift(), 0);
                    double y = value - correction, next = total + y;
                    correction = (next - total) - y;
                    total = next;
                }
                double pnl = total - baseline;
                if (!Double.isFinite(total) || !Double.isFinite(pnl)) throw new ArithmeticException("Scenario value overflow");
                results[i] = new StressTestResult(scenario.name(), baseline, total, pnl);
            }
        };
        if (pool == null) {
            try { task.run(0, inputs.size(), null); }
            catch (RuntimeException e) { throw e; }
            catch (Exception e) { throw new IllegalStateException(e); }
        } else {
            var execution = RangeDispatcher.execute(pool, inputs.size(), 1, task);
            if (!execution.failures().isEmpty()) throw new IllegalStateException("Scenario processing failed: " + execution.failures());
        }
        return List.of(results);
    }
}
