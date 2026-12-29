package com.panamatrix.risk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.portfolio.PortfolioResult;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Writes human-inspectable JSON and CSV without exporting the full loss arrays. */
public final class RiskReportWriter {
    private final ObjectMapper json = new ObjectMapper();

    public void write(Path directory, Instant calculatedAt, PortfolioResult portfolio, RiskResult historical,
            RiskResult monteCarlo, MonteCarloRiskConfig config, String historicalSource,
            List<Scenario> scenarios, List<StressTestResult> stress) throws IOException {
        Objects.requireNonNull(calculatedAt); Objects.requireNonNull(portfolio); Objects.requireNonNull(historical);
        Objects.requireNonNull(monteCarlo); Objects.requireNonNull(config); Objects.requireNonNull(historicalSource);
        if (scenarios.size() != stress.size()) throw new IllegalArgumentException("Scenario results do not match");
        for (int i = 0; i < scenarios.size(); i++)
            if (!scenarios.get(i).name().equals(stress.get(i).scenario())) throw new IllegalArgumentException("Scenario order mismatch");
        Files.createDirectories(directory);
        String timestamp = calculatedAt.toString();
        var summary = new LinkedHashMap<String, Object>();
        summary.put("calculationTimestamp", timestamp); summary.put("portfolioId", portfolio.portfolioId());
        summary.put("valuation", portfolio);
        summary.put("greekUnits", Map.of("delta", "signed underlying units, summed across symbols",
                "vega", "currency per 1.00 absolute volatility change", "theta", "currency per year of calendar time"));
        var report = new LinkedHashMap<String, Object>();
        report.put("calculationTimestamp", timestamp); report.put("portfolioId", portfolio.portfolioId());
        report.put("portfolio", summary);
        report.put("monteCarloConfiguration", config); report.put("historicalSource", historicalSource);
        report.put("assumptions", List.of("European options without dividends, repriced using Black-Scholes.",
                "Risk horizons use 252 trading days per year; option maturity decreases by the horizon. Horizons beyond expiry are rejected.",
                "Historical returns are simple returns over the stated horizon.",
                "Monte Carlo uses correlated lognormal underlying prices with common annual volatility and drift.",
                "Correlation is the common Brownian factor correlation. Implied volatilities and rates remain fixed for VaR.",
                "VaR is the nearest-rank empirical loss quantile. Expected shortfall averages the worst tail mass with a fractional boundary observation.",
                "Loss equals baseline value minus scenario value. Gains can produce negative VaR. VaR is not a maximum loss.",
                "Stress shocks are instantaneous. Spot and volatility shifts are relative, and rate shifts are absolute percentage-point changes."));
        report.put("historical", riskSummary(historical)); report.put("monteCarlo", riskSummary(monteCarlo));
        var stressRows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < scenarios.size(); i++)
            stressRows.add(Map.of("shock", scenarios.get(i), "result", stress.get(i)));
        report.put("stressTests", stressRows);
        String portfolioJson = json.writerWithDefaultPrettyPrinter().writeValueAsString(summary);
        String riskJson = json.writerWithDefaultPrettyPrinter().writeValueAsString(report);
        Files.writeString(directory.resolve("portfolio-summary.json"), portfolioJson);
        Files.writeString(directory.resolve("portfolio-risk-report.json"), riskJson);
        Files.writeString(directory.resolve("week5-risk-summary.json"), riskJson);

        var varCsv = new StringBuilder("calculation_timestamp,portfolio_id,model,horizon_trading_days,confidence_percent,observations,base_value,var,expected_shortfall,mean_loss,worst_loss,tail_observations\n");
        for (var risk : List.of(historical, monteCarlo)) {
            for (var confidence : Confidence.values()) {
                var s = risk.distribution().measure(confidence);
                row(varCsv, timestamp, portfolio.portfolioId(), risk.model(), risk.horizonDays(), confidence.percent(),
                        s.observations(), risk.baseValue(), s.valueAtRisk(), s.expectedShortfall(), s.meanLoss(), s.worstLoss(), s.tailObservations());
            }
        }
        Files.writeString(directory.resolve("var-results.csv"), varCsv);
        var stressCsv = new StringBuilder("calculation_timestamp,portfolio_id,scenario,horizon_days,spot_return,spot_overrides,relative_volatility_shift,rate_shift,baseline_value,stressed_value,pnl\n");
        for (int i = 0; i < scenarios.size(); i++) {
            var s = scenarios.get(i); var r = stress.get(i);
            row(stressCsv, timestamp, portfolio.portfolioId(), s.name(), 0, s.spotReturn(),
                    json.writeValueAsString(s.spotOverrides()), s.relativeVolatilityShift(), s.rateShift(),
                    r.baselineValue(), r.stressedValue(), r.pnl());
        }
        Files.writeString(directory.resolve("stress-test-results.csv"), stressCsv);
        Files.writeString(directory.resolve("week5-stress-test-results.csv"), stressCsv);
    }

    private static Map<String, Object> riskSummary(RiskResult r) {
        return Map.of("model", r.model(), "horizonTradingDays", r.horizonDays(), "baseValue", r.baseValue(),
                "selectedStatistics", r.statistics(), "allConfidenceLevels",
                Arrays.stream(Confidence.values()).map(r.distribution()::measure).toList());
    }
    private static void row(StringBuilder out, Object... fields) {
        var line = new StringJoiner(",");
        for (Object field : fields) {
            String value = String.valueOf(field);
            if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r"))
                value = "\"" + value.replace("\"", "\"\"") + "\"";
            line.add(value);
        }
        out.append(line).append('\n');
    }
}
