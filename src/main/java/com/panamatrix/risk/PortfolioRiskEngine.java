package com.panamatrix.risk;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.marketdata.ConcurrentMarketDataProcessor;
import com.panamatrix.marketdata.RangeDispatcher;
import com.panamatrix.portfolio.*;
import com.panamatrix.pricing.*;
import java.util.*;

/** Full portfolio revaluation under underlying return scenarios. */
public final class PortfolioRiskEngine {
    public enum PricingMode { SCALAR, VECTOR }
    @FunctionalInterface private interface Returns {
        void fill(int from, int to, double[][] spots, double[] baseSpots);
    }

    /** Each map contains simple returns over the configured horizon for every held underlying. */
    public RiskResult historical(Portfolio portfolio, MarketSnapshot market, List<Map<String, Double>> scenarios,
            RiskSettings settings, PricingMode mode, BatchProcessor pool) throws InterruptedException {
        if (scenarios == null || scenarios.isEmpty()) throw new IllegalArgumentException("Historical scenarios are required");
        String[] symbols = symbols(portfolio, market);
        double[][] returns = new double[symbols.length][scenarios.size()];
        for (int i = 0; i < scenarios.size(); i++) {
            var scenario = scenarios.get(i);
            if (scenario == null) throw new IllegalArgumentException("Missing historical scenario " + i);
            for (int s = 0; s < symbols.length; s++) {
                Double value = scenario.get(symbols[s]);
                if (value == null || !Double.isFinite(value) || value <= -1)
                    throw new IllegalArgumentException("Invalid return for " + symbols[s] + " in scenario " + i);
                returns[s][i] = value;
            }
        }
        return evaluate("historical", portfolio, market, symbols, scenarios.size(), settings, mode, pool,
                (from, to, spots, base) -> {
                    for (int s = 0; s < base.length; s++)
                        for (int i = from; i < to; i++) spots[s][i - from] = checkedSpot(base[s] * (1 + returns[s][i]));
                });
    }

    /** Simulates correlated lognormal prices with one reproducible random stream per scenario. */
    public RiskResult monteCarlo(Portfolio portfolio, MarketSnapshot market, MonteCarloRiskConfig config,
            PricingMode mode, BatchProcessor pool) throws InterruptedException {
        if (config == null) throw new IllegalArgumentException("Monte Carlo configuration is required");
        String[] symbols = symbols(portfolio, market);
        double dt = config.settings().horizonYears(), vol = config.annualVolatility();
        double drift = (config.annualDrift() - .5 * vol * vol) * dt;
        double scale = vol * Math.sqrt(dt), commonWeight = Math.sqrt(config.correlation());
        double independentWeight = Math.sqrt(1 - config.correlation());
        return evaluate("monte-carlo-gbm", portfolio, market, symbols, config.scenarios(), config.settings(), mode, pool,
                (from, to, spots, base) -> {
                    for (int i = from; i < to; i++) {
                        long seed = ConcurrentMarketDataProcessor.mix(config.seed() + 0x9e3779b97f4a7c15L * (i + 1L));
                        var random = new SplittableRandom(seed);
                        double common = commonWeight * random.nextGaussian();
                        for (int s = 0; s < base.length; s++) {
                            double z = common + independentWeight * random.nextGaussian();
                            spots[s][i - from] = checkedSpot(base[s] * Math.exp(drift + scale * z));
                        }
                    }
                });
    }

    private RiskResult evaluate(String model, Portfolio portfolio, MarketSnapshot market, String[] symbols, int count,
            RiskSettings settings, PricingMode mode, BatchProcessor pool, Returns returns) throws InterruptedException {
        if (settings == null || mode == null) throw new IllegalArgumentException("Risk settings and pricing mode are required");
        double baseValue = new PortfolioManager().value(portfolio, market).marketValue();
        double[] baseSpots = new double[symbols.length], units = new double[portfolio.positions().size()];
        int[] indices = new int[units.length];
        for (int s = 0; s < symbols.length; s++) baseSpots[s] = market.requirePrice(symbols[s]);
        for (int p = 0; p < units.length; p++) {
            var position = portfolio.positions().get(p);
            var option = position.instrument().option();
            if (option != null && settings.horizonYears() > option.yearsToMaturity())
                throw new IllegalArgumentException("Risk horizon exceeds option maturity for " + position.instrument().id());
            indices[p] = Arrays.binarySearch(symbols, position.instrument().underlying());
            units[p] = position.signedUnits();
        }
        double[] losses = new double[count];
        RangeDispatcher.RangeTask task = (from, to, workspace) -> {
            int n = to - from;
            double[][] spots = new double[symbols.length][n];
            returns.fill(from, to, spots, baseSpots);
            double[] total = new double[n], correction = new double[n];
            BatchPricingResult prices = mode == PricingMode.VECTOR ? new BatchPricingResult(n) : null;
            for (int p = 0; p < units.length; p++) {
                var position = portfolio.positions().get(p);
                var instrument = position.instrument();
                double[] underlying = spots[indices[p]];
                if (instrument.type() == Instrument.Type.OPTION && mode == PricingMode.VECTOR) {
                    var o = instrument.option();
                    VectorBlackScholesEngine.pricesOnly(underlying, n, o.strike(),
                            Math.max(0, o.yearsToMaturity() - settings.horizonYears()), o.rate(), o.volatility(), prices);
                }
                for (int i = 0; i < n; i++) {
                    double price;
                    if (instrument.type() == Instrument.Type.EQUITY) price = underlying[i];
                    else {
                        var o = instrument.option();
                        if (mode == PricingMode.VECTOR) price = o.kind() == OptionContract.Kind.CALL ? prices.callPrice[i] : prices.putPrice[i];
                        else {
                            var b = BlackScholesEngine.price(underlying[i], o.strike(),
                                    Math.max(0, o.yearsToMaturity() - settings.horizonYears()), o.rate(), o.volatility());
                            price = o.kind() == OptionContract.Kind.CALL ? b.callPrice() : b.putPrice();
                        }
                    }
                    double y = units[p] * price - correction[i], next = total[i] + y;
                    correction[i] = (next - total[i]) - y;
                    total[i] = next;
                }
            }
            for (int i = 0; i < n; i++) {
                losses[from + i] = baseValue - total[i];
                if (!Double.isFinite(losses[from + i])) throw new ArithmeticException("Non-finite scenario loss");
            }
        };
        if (pool == null) {
            for (int from = 0; from < count;) {
                int to = from + Math.min(settings.batchSize(), count - from);
                try { task.run(from, to, null); }
                catch (RuntimeException e) { throw e; }
                catch (Exception e) { throw new IllegalStateException(e); }
                from = to;
            }
        } else {
            var execution = RangeDispatcher.execute(pool, count, settings.batchSize(), task);
            if (!execution.failures().isEmpty()) throw new IllegalStateException("Risk calculation failed: " + execution.failures());
        }
        var distribution = new LossDistribution(losses);
        return new RiskResult(model, settings.horizonDays(), baseValue, distribution.measure(settings.confidence()), distribution);
    }

    private static String[] symbols(Portfolio portfolio, MarketSnapshot market) {
        PortfolioManager.validateMarket(portfolio, market);
        return portfolio.positions().stream().map(p -> p.instrument().underlying()).distinct().sorted().toArray(String[]::new);
    }
    private static double checkedSpot(double spot) {
        if (!Double.isFinite(spot) || spot <= 0) throw new ArithmeticException("Invalid scenario spot");
        return spot;
    }
}
