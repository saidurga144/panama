package com.panamatrix.benchmark;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.portfolio.*;
import com.panamatrix.risk.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

/** End-to-end portfolio operations, including result construction and risk sorting. */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class Week5PortfolioBenchmark {
    static final MarketSnapshot MARKET = new MarketSnapshot(Map.of("ACME", 100.0, "BETA", 50.0));
    static final List<Scenario> SHOCKS = StressTestRunner.standardScenarios();
    static Portfolio portfolio(int count) {
        var call = Instrument.option("C", "ACME-C", new OptionContract("ACME", OptionContract.Kind.CALL, 100, .5, .04, .22, 100));
        var put = Instrument.option("P", "BETA-P", new OptionContract("BETA", OptionContract.Kind.PUT, 50, .75, .04, .28, 100));
        var instruments = List.of(Instrument.equity("ACME"), Instrument.equity("BETA"), call, put);
        var positions = new ArrayList<PortfolioPosition>(count);
        for (int i = 0; i < count; i++) positions.add(new PortfolioPosition(instruments.get(i % 4), 1 + i % 5, 5,
                i % 3 == 0 ? PortfolioPosition.Direction.SHORT : PortfolioPosition.Direction.LONG));
        return new Portfolio("benchmark", positions);
    }

    @State(Scope.Thread)
    public static class Book {
        @Param({"100", "1000", "10000"}) public int positions;
        Portfolio portfolio;
        @Setup public void setup() { portfolio = portfolio(positions); }
    }
    @State(Scope.Thread)
    public static class RiskBook {
        @Param({"20", "100"}) public int positions;
        @Param({"256", "1024"}) public int scenarios;
        Portfolio portfolio;
        List<Map<String, Double>> history;
        RiskSettings settings;
        MonteCarloRiskConfig config;
        @Setup public void setup() {
            portfolio = portfolio(positions);
            var random = new SplittableRandom(42);
            var returns = new ArrayList<Map<String, Double>>(scenarios);
            for (int i = 0; i < scenarios; i++) returns.add(Map.of("ACME", random.nextGaussian() * .015,
                    "BETA", random.nextGaussian() * .015));
            history = List.copyOf(returns);
            settings = new RiskSettings(1, Confidence.P95, 256);
            config = new MonteCarloRiskConfig(scenarios, 42, .03, .25, .55, settings);
        }
    }
    @State(Scope.Thread)
    public static class Workers {
        BatchProcessor pool;
        @Setup public void setup() {
            int n = Math.min(4, Runtime.getRuntime().availableProcessors());
            pool = new BatchProcessor(n, n * 2, 0);
            BenchmarkTelemetry.pool = pool;
        }
        @TearDown public void close() { BenchmarkTelemetry.pool = null; pool.close(); }
    }

    @Benchmark public PortfolioResult sequentialValuation(Book b) {
        return new PortfolioManager().value(b.portfolio, MARKET);
    }
    @Benchmark public PortfolioResult parallelValuation(Book b, Workers w) throws InterruptedException {
        return new PortfolioManager().valueParallel(b.portfolio, MARKET, w.pool, 256);
    }
    @Benchmark public RiskResult historicalScalar(RiskBook b) throws InterruptedException {
        return new PortfolioRiskEngine().historical(b.portfolio, MARKET, b.history, b.settings,
                PortfolioRiskEngine.PricingMode.SCALAR, null);
    }
    @Benchmark public RiskResult historicalVector(RiskBook b) throws InterruptedException {
        return new PortfolioRiskEngine().historical(b.portfolio, MARKET, b.history, b.settings,
                PortfolioRiskEngine.PricingMode.VECTOR, null);
    }
    @Benchmark public RiskResult parallelHistoricalVector(RiskBook b, Workers w) throws InterruptedException {
        return new PortfolioRiskEngine().historical(b.portfolio, MARKET, b.history, b.settings,
                PortfolioRiskEngine.PricingMode.VECTOR, w.pool);
    }
    @Benchmark public List<StressTestResult> sequentialScenarios(Book b) throws InterruptedException {
        return new ScenarioEngine().analyze(b.portfolio, MARKET, SHOCKS, null);
    }
    @Benchmark public List<StressTestResult> parallelScenarios(Book b, Workers w) throws InterruptedException {
        return new ScenarioEngine().analyze(b.portfolio, MARKET, SHOCKS, w.pool);
    }
    @Benchmark public RiskResult sequentialMonteCarlo(RiskBook b) throws InterruptedException {
        return new PortfolioRiskEngine().monteCarlo(b.portfolio, MARKET, b.config, PortfolioRiskEngine.PricingMode.VECTOR, null);
    }
    @Benchmark public RiskResult parallelMonteCarlo(RiskBook b, Workers w) throws InterruptedException {
        return new PortfolioRiskEngine().monteCarlo(b.portfolio, MARKET, b.config, PortfolioRiskEngine.PricingMode.VECTOR, w.pool);
    }
}
