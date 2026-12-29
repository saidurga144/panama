package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.risk.*;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Runs end-to-end workflows and risk-distribution microbenchmarks with measured telemetry. */
public final class Week5BenchmarkRunner {
    private Week5BenchmarkRunner() {}
    private record Row(String name, int positions, int scenarios, int observations, double ms, double error,
            Map<String, Double> metrics) {}

    public static void main(String[] args) throws Exception {
        boolean quick = Arrays.asList(args).contains("--quick");
        double maxError = validate();
        var builder = new OptionsBuilder()
                .include("com[.]panamatrix[.]benchmark[.]Week5(PortfolioBenchmark|RiskMicrobenchmark)[.]")
                .jvmArgsAppend("--add-modules=jdk.incubator.vector", "-Xms256m", "-Xmx512m")
                .forks(quick ? 1 : 2).warmupIterations(quick ? 1 : 2).measurementIterations(quick ? 2 : 3)
                .warmupTime(TimeValue.milliseconds(quick ? 100 : 300))
                .measurementTime(TimeValue.milliseconds(quick ? 100 : 300))
                .addProfiler(GCProfiler.class).addProfiler(BenchmarkTelemetry.class).shouldFailOnError(true);
        if (quick) builder.param("positions", "20", "100").param("scenarios", "256").param("count", "256");
        var rows = new ArrayList<Row>();
        for (var result : new Runner(builder.build()).run()) {
            var p = result.getParams();
            var keys = p.getParamsKeys();
            int positions = keys.contains("positions") ? Integer.parseInt(p.getParam("positions")) : 0;
            int scenarios = keys.contains("scenarios") ? Integer.parseInt(p.getParam("scenarios"))
                    : p.getBenchmark().contains("Scenarios") ? 8 : 0;
            int observations = keys.contains("count") ? Integer.parseInt(p.getParam("count")) : 0;
            var metrics = new TreeMap<String, Double>();
            result.getSecondaryResults().forEach((k, v) -> metrics.put(k, v.getScore()));
            rows.add(new Row(p.getBenchmark().substring(p.getBenchmark().lastIndexOf('.') + 1),
                    positions, scenarios, observations, result.getPrimaryResult().getScore(),
                    result.getPrimaryResult().getScoreError(), metrics));
        }
        var csv = new StringBuilder("benchmark,positions,scenarios,observations,ms_per_operation,score_error_ms,speedup_vs_baseline,position_valuations_per_second,scenarios_per_second,heap_used_bytes,process_virtual_bytes,allocation_bytes_per_op,allocation_mb_per_sec,cpu_utilization_ratio,gc_count,gc_time_ms,queue_wait_mean_ns,preflight_max_loss_difference\n");
        for (var r : rows) {
            String baseline = switch (r.name) {
                case "parallelValuation" -> "sequentialValuation";
                case "historicalVector", "parallelHistoricalVector" -> "historicalScalar";
                case "parallelScenarios" -> "sequentialScenarios";
                case "parallelMonteCarlo" -> "sequentialMonteCarlo";
                case "sequentialValuation", "historicalScalar", "sequentialScenarios", "sequentialMonteCarlo" -> r.name;
                default -> null;
            };
            Double speedup = baseline == null ? null : rows.stream()
                    .filter(x -> x.name.equals(baseline) && x.positions == r.positions && x.scenarios == r.scenarios)
                    .findFirst().orElseThrow().ms / r.ms;
            double operationsPerSecond = 1000 / r.ms;
            var m = r.metrics;
            Object[] fields = {r.name, r.positions, r.scenarios, r.observations, r.ms, r.error, speedup,
                    r.positions == 0 ? null : r.positions * (double) Math.max(1, r.scenarios) * operationsPerSecond,
                    r.scenarios == 0 ? null : r.scenarios * operationsPerSecond, m.get("runtime.heap.used"),
                    m.get("runtime.process.virtual"), m.get("gc.alloc.rate.norm"), m.get("gc.alloc.rate"),
                    m.get("runtime.cpu.utilization"), m.get("gc.count"), m.get("gc.time"), m.get("queue.wait.mean"), maxError};
            var line = new StringJoiner(",");
            for (Object value : fields) line.add(value == null ? "" : value.toString());
            csv.append(line).append('\n');
        }
        if (rows.isEmpty()) throw new IllegalStateException("No benchmark results");
        Files.createDirectories(Path.of("reports"));
        Files.writeString(Path.of("reports/week5-portfolio-benchmark.csv"), csv);
        var metadata = new LinkedHashMap<String, Object>();
        metadata.put("generatedAt", Instant.now().toString()); metadata.put("jdk", System.getProperty("java.version"));
        metadata.put("os", System.getProperty("os.name")); metadata.put("architecture", System.getProperty("os.arch"));
        metadata.put("logicalProcessors", Runtime.getRuntime().availableProcessors());
        metadata.put("workers", Math.min(4, Runtime.getRuntime().availableProcessors()));
        metadata.put("configuration", Map.of("forks", quick ? 1 : 2, "warmups", quick ? 1 : 2,
                "measurements", quick ? 2 : 3, "iterationMillis", quick ? 100 : 300, "heap", "256m-512m"));
        metadata.put("preflightMaxLossDifference", maxError);
        metadata.put("notes", List.of("End-to-end operations include validation, result construction and sorting for risk.",
                "Risk baseline is historical scalar or sequential vector Monte Carlo. Scenario baseline is sequential.",
                "Position throughput counts position-scenario valuations for scenario and risk operations.",
                "Microbenchmarks have no speedup baseline. CPU is normalized by logical processor count.",
                "Heap is sampled at iteration end. Virtual memory is committed virtual memory.",
                "The accuracy field is the maximum scalar/vector Monte Carlo loss difference in a separate preflight."));
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(Path.of("reports/week5-benchmark-metadata.json").toFile(), metadata);
        System.out.println("Week 5 benchmark completed " + rows.size() + " configurations.");
    }

    private static double validate() throws Exception {
        var p = Week5PortfolioBenchmark.portfolio(20);
        var market = Week5PortfolioBenchmark.MARKET;
        var config = new MonteCarloRiskConfig(512, 42, .03, .25, .55, new RiskSettings(1, Confidence.P95, 127));
        var engine = new PortfolioRiskEngine();
        var scalar = engine.monteCarlo(p, market, config, PortfolioRiskEngine.PricingMode.SCALAR, null).distribution().sortedLosses();
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            var vector = engine.monteCarlo(p, market, config, PortfolioRiskEngine.PricingMode.VECTOR, pool).distribution().sortedLosses();
            double max = 0;
            for (int i = 0; i < scalar.length; i++) max = Math.max(max, Math.abs(scalar[i] - vector[i]));
            if (!(max < 1e-7)) throw new IllegalStateException("Risk validation failed: " + max);
            return max;
        }
    }
}
