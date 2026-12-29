package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.pricing.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.*;

/** Measures the complete Week 3 acceptance matrix and sampled batch latency. */
public final class Week3AcceptanceRunner {
    private Week3AcceptanceRunner() {}
    private record Row(String name, int size, double ms, double error, Map<String, Double> metrics) {}

    public static void main(String[] args) throws Exception {
        boolean quick = Arrays.asList(args).contains("--quick");
        var accuracy = validate(100_000);
        var avg = options(quick, "com[.]panamatrix[.]benchmark[.]Week3AcceptanceBenchmark[.]", false);
        var rows = new ArrayList<Row>();
        for (var result : new Runner(avg.build()).run()) {
            var p = result.getParams();
            var metrics = new TreeMap<String, Double>();
            result.getSecondaryResults().forEach((k, v) -> metrics.put(k, v.getScore()));
            rows.add(new Row(p.getBenchmark().substring(p.getBenchmark().lastIndexOf('.') + 1),
                    Integer.parseInt(p.getParam("size")), result.getPrimaryResult().getScore(),
                    result.getPrimaryResult().getScoreError(), metrics));
        }
        String samplePattern = "com[.]panamatrix[.]benchmark[.]Week3AcceptanceBenchmark[.]"
                + "(objectIngestion|offHeapIngestion|scalarPipeline|vectorPipeline|floatPipeline|scalarEndToEnd|vectorEndToEnd|floatEndToEnd)";
        var samples = new ArrayList<Map<String, Object>>();
        var latency = new StringBuilder("benchmark,instruments,mean_ms,p95_ms,p99_ms\n");
        for (var result : new Runner(options(quick, samplePattern, true).build()).run()) {
            var p = result.getParams(); var primary = result.getPrimaryResult();
            String name = p.getBenchmark().substring(p.getBenchmark().lastIndexOf('.') + 1);
            int size = Integer.parseInt(p.getParam("size"));
            double p95 = primary.getStatistics().getPercentile(95), p99 = primary.getStatistics().getPercentile(99);
            latency.append(name).append(',').append(size).append(',').append(primary.getScore())
                    .append(',').append(p95).append(',').append(p99).append('\n');
            samples.add(Map.of("benchmark", name, "instruments", size, "meanMs", primary.getScore(), "p95Ms", p95, "p99Ms", p99));
        }
        var csv = new StringBuilder("benchmark,instruments,ms_per_batch,score_error_ms,instruments_per_second,speedup_vs_scalar_or_object,allocation_bytes_per_op,allocation_mb_per_sec,gc_count,gc_time_ms,heap_used_bytes,process_virtual_bytes,cpu_utilization_ratio,offheap_buffer_bytes,float_workspace_bytes,heap_utilization_ratio,offheap_utilization_ratio\n");
        var measurements = new ArrayList<Map<String, Object>>();
        for (var r : rows) {
            String baseline = switch (r.name) {
                case "objectIngestion", "offHeapIngestion" -> "objectIngestion";
                case "scalarPrices", "vectorPrices", "floatPrices" -> "scalarPrices";
                case "scalarGreeks", "vectorGreeks", "floatGreeks" -> "scalarGreeks";
                case "scalarPipeline", "vectorPipeline", "floatPipeline" -> "scalarPipeline";
                case "scalarEndToEnd", "vectorEndToEnd", "floatEndToEnd" -> "scalarEndToEnd";
                default -> throw new IllegalStateException("Unknown benchmark " + r.name);
            };
            double base = rows.stream().filter(x -> x.name.equals(baseline) && x.size == r.size).findFirst().orElseThrow().ms;
            long offheap = r.name.contains("Ingestion") || r.name.contains("Pipeline") || r.name.contains("EndToEnd") ? r.size * 48L : 0;
            long floatWorkspace = r.name.startsWith("float") ? r.size * 4L + FloatVectorBlackScholesEngine.laneCount() * 4L : 0;
            var m = r.metrics;
            Double heapUsed = m.get("runtime.heap.used");
            double offheapUtilization = offheap > 0 && !r.name.equals("objectIngestion") ? 1 : 0;
            Object[] fields = {r.name, r.size, r.ms, r.error, r.size * 1000.0 / r.ms, base / r.ms,
                    m.get("gc.alloc.rate.norm"), m.get("gc.alloc.rate"), m.get("gc.count"), m.get("gc.time"),
                    heapUsed, m.get("runtime.process.virtual"), m.get("runtime.cpu.utilization"), offheap, floatWorkspace,
                    heapUsed == null ? null : heapUsed / (512.0 * 1024 * 1024), offheapUtilization};
            var line = new StringJoiner(",");
            for (Object value : fields) line.add(value == null ? "" : value.toString());
            csv.append(line).append('\n');
            var entry = new LinkedHashMap<String, Object>();
            entry.put("benchmark", r.name); entry.put("instruments", r.size); entry.put("milliseconds", r.ms);
            entry.put("scoreErrorMs", r.error); entry.put("instrumentsPerSecond", r.size * 1000.0 / r.ms);
            entry.put("speedup", base / r.ms); entry.put("offHeapBufferBytes", offheap);
            entry.put("floatWorkspaceBytes", floatWorkspace); entry.put("metrics", m);
            entry.put("heapUtilizationRatio", heapUsed == null ? null : heapUsed / (512.0 * 1024 * 1024));
            entry.put("offHeapUtilizationRatio", offheapUtilization);
            measurements.add(entry);
        }
        if (rows.isEmpty() || samples.isEmpty()) throw new IllegalStateException("Missing benchmark results");
        Files.createDirectories(Path.of("reports"));
        Files.writeString(Path.of("reports/week3-acceptance-benchmark.csv"), csv);
        Files.writeString(Path.of("reports/week3-latency-benchmark.csv"), latency);
        var summary = new LinkedHashMap<String, Object>();
        summary.put("generatedAt", Instant.now().toString()); summary.put("jdk", System.getProperty("java.version"));
        summary.put("os", System.getProperty("os.name")); summary.put("architecture", System.getProperty("os.arch"));
        summary.put("logicalProcessors", Runtime.getRuntime().availableProcessors());
        summary.put("doubleLanes", VectorBlackScholesEngine.laneCount());
        summary.put("floatLanes", FloatVectorBlackScholesEngine.laneCount());
        summary.put("floatVectorBits", FloatVectorBlackScholesEngine.vectorBitSize());
        summary.put("configuration", Map.of("averageForks", quick ? 1 : 2, "sampleForks", 1,
                "warmups", quick ? 1 : 2, "measurements", quick ? 2 : 3, "iterationMillis", quick ? 100 : 300,
                "heap", "256m-512m", "seed", 42));
        summary.put("maximumAbsoluteErrorsVsScalar", accuracy);
        summary.put("notes", List.of("Average-time and sampled-latency runs are separate JMH executions.",
                "Ingestion copies pre-generated identical ticks. End-to-end includes seeded generation, ingestion, reading and pricing.",
                "Allocation is Java heap allocation. Explicit off-heap and float scratch sizes exclude JVM overhead.",
                "Heap usage is sampled at iteration end; virtual memory is committed virtual memory.",
                "Heap utilization uses the configured 512 MiB maximum. Off-heap utilization describes the logical batch occupancy.",
                "Float SIMD uses a reusable workspace and falls back to double for unsupported inputs.",
                "Price and Greek errors are absolute maxima on 100,000 deterministic spots with standard terms.",
                "Sample percentiles describe complete batches and depend on JMH sampling and host scheduling."));
        summary.put("measurements", measurements); summary.put("latency", samples);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(Path.of("reports/week3-acceptance-summary.json").toFile(), summary);
        System.out.println("Week 3 acceptance: " + rows.size() + " average and " + samples.size() + " latency configurations.");
    }

    private static ChainedOptionsBuilder options(boolean quick, String pattern, boolean sample) {
        var b = new OptionsBuilder().include(pattern).mode(sample ? Mode.SampleTime : Mode.AverageTime)
                .timeUnit(TimeUnit.MILLISECONDS)
                .jvmArgsAppend("--add-modules=jdk.incubator.vector", "-Xms256m", "-Xmx512m")
                .forks(quick || sample ? 1 : 2).warmupIterations(quick ? 1 : 2)
                .measurementIterations(quick ? 2 : 3).warmupTime(TimeValue.milliseconds(quick ? 100 : 300))
                .measurementTime(TimeValue.milliseconds(quick ? 100 : 300)).shouldFailOnError(true);
        if (!sample) b.addProfiler(GCProfiler.class).addProfiler(BenchmarkTelemetry.class);
        if (quick) b.param("size", "1000", "10000");
        return b;
    }

    private static Map<String, Object> validate(int n) {
        double[] spots = new double[n];
        for (int i = 0; i < n; i++) spots[i] = 80 + (i % 257) * .16;
        var d = new BatchPricingResult(n); var f = new BatchPricingResult(n);
        VectorBlackScholesEngine.price(spots, n, 100, 1, .05, .2, d);
        boolean used = FloatVectorBlackScholesEngine.price(spots, n, 100, 1, .05, .2, f,
                new FloatVectorBlackScholesEngine.Workspace(n));
        String[] fields = {"callPrice", "putPrice", "callDelta", "putDelta", "gamma", "vega", "callTheta", "putTheta"};
        double[] doubleMax = new double[fields.length], floatMax = new double[fields.length];
        double[][] da = {d.callPrice, d.putPrice, d.callDelta, d.putDelta, d.gamma, d.vega, d.callTheta, d.putTheta};
        double[][] fa = {f.callPrice, f.putPrice, f.callDelta, f.putDelta, f.gamma, f.vega, f.callTheta, f.putTheta};
        for (int i = 0; i < n; i++) {
            var p = BlackScholesEngine.price(spots[i], 100, 1, .05, .2);
            var g = GreeksEngine.calculate(spots[i], 100, 1, .05, .2, p);
            double[] ref = {p.callPrice(), p.putPrice(), g.callDelta(), g.putDelta(), g.gamma(), g.callVega(), g.callTheta(), g.putTheta()};
            for (int j = 0; j < fields.length; j++) {
                doubleMax[j] = Math.max(doubleMax[j], Math.abs(ref[j] - da[j][i]));
                floatMax[j] = Math.max(floatMax[j], Math.abs(ref[j] - fa[j][i]));
            }
        }
        var doubles = new LinkedHashMap<String, Double>(); var floats = new LinkedHashMap<String, Double>();
        double[] limits = {2e-4, 2e-4, 2e-6, 2e-6, 2e-7, 2e-4, 1e-3, 1e-3};
        for (int j = 0; j < fields.length; j++) {
            if (!(doubleMax[j] < 1e-9) || !(floatMax[j] < limits[j]))
                throw new IllegalStateException("Numerical validation failed for " + fields[j]);
            doubles.put(fields[j], doubleMax[j]); floats.put(fields[j], floatMax[j]);
        }
        return Map.of("doubleVector", doubles, "floatVector", floats, "floatSimdUsed", used);
    }
}
