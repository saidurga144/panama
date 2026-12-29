package com.panamatrix.risk;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.portfolio.*;
import java.util.List;

/** Standard stress shocks can be supplemented with custom scenarios. */
public final class StressTestRunner {
    public static List<Scenario> standardScenarios() {
        return List.of(
                Scenario.market("Spot -5%", -.05, 0, 0),
                Scenario.market("Spot -10%", -.10, 0, 0),
                Scenario.market("Spot -20%", -.20, 0, 0),
                Scenario.market("Spot +5%", .05, 0, 0),
                Scenario.market("Volatility +10% relative", 0, .10, 0),
                Scenario.market("Volatility +20% relative", 0, .20, 0),
                Scenario.market("Rate +1 percentage point", 0, 0, .01),
                Scenario.market("Combined shock", -.20, .20, .01));
    }
    public List<StressTestResult> run(Portfolio portfolio, MarketSnapshot market, BatchProcessor pool)
            throws InterruptedException {
        return new ScenarioEngine().analyze(portfolio, market, standardScenarios(), pool);
    }
}
