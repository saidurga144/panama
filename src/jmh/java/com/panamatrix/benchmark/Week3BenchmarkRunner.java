package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.pricing.*;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

/** Runs JMH and derives the Week 3 CSV and JSON reports from measured results. */
public final class Week3BenchmarkRunner {
    public record Measurement(double milliseconds, double allocatedBytesPerOp, double allocationMBPerSecond) {}
    public record Accuracy(double callPrice, double putPrice, double delta, double vega, double theta) {}
    private Week3BenchmarkRunner() {}

    public static void main(String[] args) throws Exception {
        boolean quick = Arrays.asList(args).contains("--quick");
        var options = new OptionsBuilder()
                .include("com[.]panamatrix[.]benchmark[.](MarketIngestionBenchmark|FinancialBatchBenchmark|MarketPipelineBenchmark)[.]")
                .jvmArgsAppend("--add-modules=jdk.incubator.vector", "-Xms256m", "-Xmx256m")
                .forks(quick ? 1 : 2)
                .warmupIterations(quick ? 1 : 2).measurementIterations(quick ? 1 : 3)
                .warmupTime(TimeValue.milliseconds(quick ? 100 : 500))
                .measurementTime(TimeValue.milliseconds(quick ? 100 : 500))
                .addProfiler(GCProfiler.class).shouldFailOnError(true).build();
        var measurements = new TreeMap<Integer, Map<String, Measurement>>();
        for (RunResult result : new Runner(options).run()) {
            int size = Integer.parseInt(result.getParams().getParam("size"));
            String name = result.getParams().getBenchmark();
            name = name.substring(name.lastIndexOf('.') + 1);
            double bytes = result.getSecondaryResults().get("gc.alloc.rate.norm").getScore();
            double rate = result.getSecondaryResults().get("gc.alloc.rate").getScore();
            measurements.computeIfAbsent(size, ignored -> new TreeMap<>())
                    .put(name, new Measurement(result.getPrimaryResult().getScore(), bytes, rate));
        }
        if (measurements.isEmpty()) throw new IllegalStateException("No benchmark results");
        Path reports = Path.of("reports");
        Files.createDirectories(reports);
        var ingestion = new StringBuilder("ticks,object_ms,offheap_ms,object_ticks_per_sec,offheap_ticks_per_sec,object_alloc_bytes_per_op,offheap_alloc_bytes_per_op,object_alloc_mb_per_sec,offheap_alloc_mb_per_sec,offheap_buffer_bytes,buffer_utilization\n");
        var pricing = new StringBuilder("batch_size,scalar_ms,vector_ms,speedup,scalar_alloc_bytes_per_op,vector_alloc_bytes_per_op,max_call_error,max_put_error\n");
        var greeks = new StringBuilder("batch_size,scalar_ms,vector_ms,speedup,scalar_alloc_bytes_per_op,vector_alloc_bytes_per_op,max_delta_error,max_vega_error,max_theta_error\n");
        var accuracy = new TreeMap<Integer, Accuracy>();
        for (var entry : measurements.entrySet()) {
            int size = entry.getKey();
            var m = entry.getValue();
            var obj = require(m, "objectIngestion"); var off = require(m, "offHeapIngestion");
            ingestion.append(row(size, obj.milliseconds(), off.milliseconds(), size * 1000.0 / obj.milliseconds(),
                    size * 1000.0 / off.milliseconds(), obj.allocatedBytesPerOp(), off.allocatedBytesPerOp(),
                    obj.allocationMBPerSecond(), off.allocationMBPerSecond(), size * 48L, 1.0));
            var sp = require(m, "scalarPrices"); var vp = require(m, "vectorPrices");
            var sg = require(m, "scalarGreeks"); var vg = require(m, "vectorGreeks");
            Accuracy a = accuracy(size);
            accuracy.put(size, a);
            pricing.append(row(size, sp.milliseconds(), vp.milliseconds(), sp.milliseconds() / vp.milliseconds(),
                    sp.allocatedBytesPerOp(), vp.allocatedBytesPerOp(), a.callPrice(), a.putPrice()));
            greeks.append(row(size, sg.milliseconds(), vg.milliseconds(), sg.milliseconds() / vg.milliseconds(),
                    sg.allocatedBytesPerOp(), vg.allocatedBytesPerOp(), a.delta(), a.vega(), a.theta()));
            require(m, "scalarPipeline"); require(m, "vectorPipeline");
        }
        Files.writeString(reports.resolve("week3-ingestion-benchmark.csv"), ingestion);
        Files.writeString(reports.resolve("week3-pricing-benchmark.csv"), pricing);
        Files.writeString(reports.resolve("week3-greeks-benchmark.csv"), greeks);
        var summary = new LinkedHashMap<String, Object>();
        summary.put("generatedAt", Instant.now().toString());
        summary.put("jdk", System.getProperty("java.version"));
        summary.put("os", System.getProperty("os.name"));
        summary.put("architecture", System.getProperty("os.arch"));
        summary.put("logicalProcessors", Runtime.getRuntime().availableProcessors());
        summary.put("vectorLanes", VectorBlackScholesEngine.laneCount());
        summary.put("configuration", Map.of("forks", quick ? 1 : 2, "warmupIterations", quick ? 1 : 2,
                "measurementIterations", quick ? 1 : 3, "iterationMillis", quick ? 100 : 500,
                "seed", 42, "heap", "256m", "mode", "average time"));
        summary.put("measurements", measurements);
        summary.put("maximumAbsoluteErrors", accuracy);
        summary.put("notes", List.of("Ingestion compares validated copies of pre-generated identical ticks.",
                "Pipeline latency is milliseconds per batch. Allocation rate is JMH GC profiler MB/sec.",
                "Off-heap buffer bytes exclude JVM and object overhead. Allocation bytes per op describe Java heap allocation.",
                "Scalar Greeks include the scalar pricing intermediates. Vector functions use the same CDF approximation."));
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(reports.resolve("week3-performance-summary.json").toFile(), summary);
        System.out.println("Week 3 reports written to " + reports.toAbsolutePath());
    }

    private static Measurement require(Map<String, Measurement> m, String name) {
        var result = m.get(name);
        if (result == null) throw new IllegalStateException("Missing JMH result: " + name);
        return result;
    }

    private static String row(Object... values) {
        var joiner = new StringJoiner(",");
        for (Object value : values) joiner.add(value.toString());
        return joiner + System.lineSeparator();
    }

    private static Accuracy accuracy(int size) {
        double[] spots = new double[size];
        for (int i = 0; i < size; i++) spots[i] = FinancialBatchBenchmark.spotAt(i);
        var out = new BatchPricingResult(size);
        VectorBlackScholesEngine.price(spots, size, 100, 1, .05, .2, out);
        double call = 0, put = 0, delta = 0, vega = 0, theta = 0;
        for (int i = 0; i < size; i++) {
            var p = BlackScholesEngine.price(spots[i], 100, 1, .05, .2);
            var g = GreeksEngine.calculate(spots[i], 100, 1, .05, .2, p);
            call = Math.max(call, Math.abs(p.callPrice() - out.callPrice[i]));
            put = Math.max(put, Math.abs(p.putPrice() - out.putPrice[i]));
            delta = Math.max(delta, Math.max(Math.abs(g.callDelta() - out.callDelta[i]), Math.abs(g.putDelta() - out.putDelta[i])));
            vega = Math.max(vega, Math.abs(g.callVega() - out.vega[i]));
            theta = Math.max(theta, Math.max(Math.abs(g.callTheta() - out.callTheta[i]), Math.abs(g.putTheta() - out.putTheta[i])));
        }
        return new Accuracy(call, put, delta, vega, theta);
    }
}
