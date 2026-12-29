package com.panamatrix.portfolio;

import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.marketdata.RangeDispatcher;
import com.panamatrix.pricing.BlackScholesEngine;
import java.util.Arrays;

/** Values positions against underlying marks and aggregates in original position order. */
public final class PortfolioManager {
    public PortfolioResult value(Portfolio portfolio, MarketSnapshot market) {
        validateMarket(portfolio, market);
        var values = new PortfolioResult.PositionValue[portfolio.positions().size()];
        for (int i = 0; i < values.length; i++) values[i] = position(portfolio.positions().get(i), market);
        return aggregate(portfolio, values);
    }

    public PortfolioResult valueParallel(Portfolio portfolio, MarketSnapshot market, BatchProcessor pool, int batchSize)
            throws InterruptedException {
        validateMarket(portfolio, market);
        var values = new PortfolioResult.PositionValue[portfolio.positions().size()];
        var execution = RangeDispatcher.execute(pool, values.length, batchSize, (from, to, workspace) -> {
            for (int i = from; i < to; i++) values[i] = position(portfolio.positions().get(i), market);
        });
        if (!execution.failures().isEmpty()) throw new IllegalStateException("Portfolio valuation failed: " + execution.failures());
        return aggregate(portfolio, values);
    }

    public static void validateMarket(Portfolio portfolio, MarketSnapshot market) {
        if (portfolio == null || market == null) throw new IllegalArgumentException("Portfolio and market are required");
        for (var p : portfolio.positions()) market.requirePrice(p.instrument().underlying());
    }

    private static PortfolioResult.PositionValue position(PortfolioPosition p, MarketSnapshot market) {
        double spot = market.requirePrice(p.instrument().underlying()), units = p.signedUnits();
        double price = spot, delta = units, vega = 0, theta = 0;
        if (p.instrument().type() == Instrument.Type.OPTION) {
            var o = p.instrument().option();
            var b = BlackScholesEngine.price(spot, o.strike(), o.yearsToMaturity(), o.rate(), o.volatility());
            var g = GreeksEngine.calculate(spot, o.strike(), o.yearsToMaturity(), o.rate(), o.volatility(), b);
            boolean call = o.kind() == OptionContract.Kind.CALL;
            price = call ? b.callPrice() : b.putPrice();
            delta = units * (call ? g.callDelta() : g.putDelta());
            vega = units * (call ? g.callVega() : g.putVega());
            theta = units * (call ? g.callTheta() : g.putTheta());
        }
        double value = units * price, pnl = units * (price - p.entryPrice());
        finite(value, pnl, delta, vega, theta);
        return new PortfolioResult.PositionValue(p, price, value, pnl, delta, vega, theta);
    }

    /** Reprices a position for a scenario. Spot is already shocked and horizon is in years. */
    public static double valueAt(PortfolioPosition p, double spot, double relativeVolShift, double rateShift, double horizonYears) {
        if (!OptionContract.positive(spot) || !Double.isFinite(relativeVolShift) || relativeVolShift <= -1
                || !Double.isFinite(rateShift) || !Double.isFinite(horizonYears) || horizonYears < 0)
            throw new IllegalArgumentException("Invalid valuation scenario");
        double price = spot;
        if (p.instrument().type() == Instrument.Type.OPTION) {
            var o = p.instrument().option();
            if (horizonYears > o.yearsToMaturity())
                throw new IllegalArgumentException("Scenario horizon exceeds option maturity for " + p.instrument().id());
            var b = BlackScholesEngine.price(spot, o.strike(), Math.max(0, o.yearsToMaturity() - horizonYears),
                    o.rate() + rateShift, o.volatility() * (1 + relativeVolShift));
            price = o.kind() == OptionContract.Kind.CALL ? b.callPrice() : b.putPrice();
        }
        double value = p.signedUnits() * price;
        finite(value);
        return value;
    }

    private static PortfolioResult aggregate(Portfolio portfolio, PortfolioResult.PositionValue[] values) {
        var sums = new Sum[6];
        Arrays.setAll(sums, ignored -> new Sum());
        for (var v : values) {
            sums[v.position().instrument().type() == Instrument.Type.EQUITY ? 0 : 1].add(v.marketValue());
            sums[2].add(v.unrealizedPnl()); sums[3].add(v.delta()); sums[4].add(v.vega()); sums[5].add(v.theta());
        }
        double total = sums[0].value + sums[1].value;
        finite(total);
        return new PortfolioResult(portfolio.id(), Arrays.asList(values), sums[0].value, sums[1].value, total,
                sums[2].value, sums[3].value, sums[4].value, sums[5].value);
    }

    private static void finite(double... values) {
        for (double value : values) if (!Double.isFinite(value)) throw new ArithmeticException("Non-finite portfolio value");
    }
    private static final class Sum {
        double value, correction;
        void add(double x) {
            double y = x - correction, t = value + y;
            correction = (t - value) - y;
            value = t;
            finite(value);
        }
    }
}
