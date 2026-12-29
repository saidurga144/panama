package com.panamatrix.risk;

import com.panamatrix.marketdata.*;
import com.panamatrix.portfolio.*;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

/** Reproducible synthetic example. All prices and positions are illustrative. */
public final class Week5RiskDemo {
    public record Result(double marketValue, double historicalVar95, double monteCarloVar95, double monteCarloEs95) {}
    private Week5RiskDemo() {}
    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args.length == 0 ? "reports" : args[0]);
        var result = run(directory, Instant.now());
        System.out.printf(Locale.ROOT, "Portfolio %.4f, historical VaR95 %.4f, Monte Carlo VaR95 %.4f%n",
                result.marketValue(), result.historicalVar95(), result.monteCarloVar95());
    }

    /** Executes the complete synthetic workflow, including report serialization and file writes. */
    public static Result run(Path directory, Instant calculatedAt) throws Exception {
        var call = Instrument.option("ACME-C-100", "ACME-C", new OptionContract("ACME", OptionContract.Kind.CALL,
                100, .5, .04, .22, 100));
        var put = Instrument.option("BETA-P-50", "BETA-P", new OptionContract("BETA", OptionContract.Kind.PUT,
                50, .75, .04, .28, 100));
        var portfolio = new Portfolio("synthetic-demo", List.of(
                new PortfolioPosition(Instrument.equity("ACME"), 120, 95, PortfolioPosition.Direction.LONG),
                new PortfolioPosition(Instrument.equity("BETA"), 80, 53, PortfolioPosition.Direction.SHORT),
                new PortfolioPosition(call, 3, 7, PortfolioPosition.Direction.SHORT),
                new PortfolioPosition(put, 2, 4, PortfolioPosition.Direction.LONG)));
        MarketSnapshot market;
        try (var ticks = new MarketDataBuffer(2)) {
            ticks.append(1, 100, 1000, 1700000000000L, 99.99, 100.01);
            ticks.append(2, 50, 1000, 1700000000000L, 49.99, 50.01);
            market = MarketSnapshot.from(ticks, id -> switch (id) {
                case 1 -> "ACME"; case 2 -> "BETA"; default -> throw new IllegalArgumentException("Unknown symbol");
            });
        }
        var historical = syntheticHistory();
        var settings = new RiskSettings(1, Confidence.P95, 512);
        var config = new MonteCarloRiskConfig(20_000, 42, .03, .25, .55, settings);
        int workers = Math.min(4, Runtime.getRuntime().availableProcessors());
        try (var pool = new BatchProcessor(workers, workers * 2, 0)) {
            var valuation = new PortfolioManager().valueParallel(portfolio, market, pool, 2);
            var engine = new PortfolioRiskEngine();
            var h = engine.historical(portfolio, market, historical, settings, PortfolioRiskEngine.PricingMode.VECTOR, pool);
            var mc = engine.monteCarlo(portfolio, market, config, PortfolioRiskEngine.PricingMode.VECTOR, pool);
            var scenarios = StressTestRunner.standardScenarios();
            var stress = new ScenarioEngine().analyze(portfolio, market, scenarios, pool);
            new RiskReportWriter().write(directory, calculatedAt, valuation, h, mc, config,
                    "252 synthetic one-day correlated lognormal returns, seed 12345", scenarios, stress);
            return new Result(valuation.marketValue(), h.statistics().valueAtRisk(), mc.statistics().valueAtRisk(),
                    mc.statistics().expectedShortfall());
        }
    }
    public static List<Map<String, Double>> syntheticHistory() {
        var random = new SplittableRandom(12345);
        var history = new ArrayList<Map<String, Double>>();
        double dt = 1.0 / 252, scale = .25 * Math.sqrt(dt), drift = -.5 * .25 * .25 * dt;
        for (int i = 0; i < 252; i++) {
            double common = Math.sqrt(.55) * random.nextGaussian();
            double a = common + Math.sqrt(.45) * random.nextGaussian();
            double b = common + Math.sqrt(.45) * random.nextGaussian();
            history.add(Map.of("ACME", Math.expm1(drift + scale * a), "BETA", Math.expm1(drift + scale * b)));
        }
        return List.copyOf(history);
    }
}
