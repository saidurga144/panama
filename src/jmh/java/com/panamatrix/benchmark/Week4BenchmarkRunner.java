package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.pricing.*;
import com.panamatrix.simulation.*;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;
import java.nio.file.*;
import java.time.Instant;
import java.lang.management.ManagementFactory;
import com.sun.management.OperatingSystemMXBean;
import java.util.*;
import java.util.stream.IntStream;

/** Runs the Week 4 matrix and exports observed JMH results. */
public final class Week4BenchmarkRunner {
    private Week4BenchmarkRunner() {}
    private record Row(String benchmark, String mode, int size, int workers, double ms,
            double error, Map<String, Double> metrics) {}

    public static void main(String[] args) throws Exception {
        boolean quick = Arrays.asList(args).contains("--quick");
        int processors = Runtime.getRuntime().availableProcessors();
        String[] workers = IntStream.of(1, 2, 4, 8, processors).distinct()
                .filter(n -> n <= processors && (!quick || n == 1 || n == Math.min(4, processors)))
                .mapToObj(Integer::toString).toArray(String[]::new);
        // Include the quick-run upper bound when it is not a power of two.
        if (quick && processors > 1 && processors < 4 && workers.length == 1)
            workers = new String[]{"1", Integer.toString(processors)};
        var accuracy = validate();
        var options = new OptionsBuilder()
                .include("com[.]panamatrix[.]benchmark[.]Week4Benchmarks[.]")
                .param("workers", workers)
                .param("size", quick ? new String[]{"10000", "100000"} : new String[]{"10000", "100000", "1000000"})
                .param("paths", quick ? new String[]{"100000"} : new String[]{"100000", "1000000"})
                .jvmArgsAppend("--add-modules=jdk.incubator.vector", "-Xms256m", "-Xmx512m")
                .forks(quick ? 1 : 2).warmupIterations(quick ? 1 : 2)
                .measurementIterations(quick ? 2 : 3)
                .warmupTime(TimeValue.milliseconds(quick ? 100 : 300))
                .measurementTime(TimeValue.milliseconds(quick ? 100 : 300))
                .addProfiler(GCProfiler.class).addProfiler(BenchmarkTelemetry.class)
                .shouldFailOnError(true).build();
        var rows = new ArrayList<Row>();
        for (var result : new Runner(options).run()) {
            var p = result.getParams();
            String name = p.getBenchmark().substring(p.getBenchmark().lastIndexOf('.') + 1);
            int size = Integer.parseInt(p.getParam(name.contains("MonteCarlo") ? "paths" : "size"));
            int count = name.startsWith("parallel") ? Integer.parseInt(p.getParam("workers")) : 1;
            var metrics = new TreeMap<String, Double>();
            result.getSecondaryResults().forEach((key, value) -> metrics.put(key, value.getScore()));
            rows.add(new Row(name, p.getParam("mode"), size, count, result.getPrimaryResult().getScore(),
                    result.getPrimaryResult().getScoreError(), metrics));
        }
        if (rows.isEmpty()) throw new IllegalStateException("No benchmark results");
        var csv = new StringBuilder("benchmark,mode,units,workers,ms_per_operation,score_error_ms,units_per_second,speedup_vs_scalar_sequential,speedup_vs_same_mode_sequential_or_one_worker,cpu_utilization_ratio,heap_used_bytes,process_virtual_bytes,allocation_bytes_per_op,allocation_mb_per_sec,gc_count,gc_time_ms,workspace_offheap_bytes,queue_utilization,queue_wait_mean_ns,queue_batch_mean_ns,queue_batch_max_cumulative_ns,delayed_batches,rejected_batches\n");
        var exported = new ArrayList<Map<String, Object>>();
        for (Row r : rows) {
            String seq = r.benchmark.contains("MonteCarlo") ? "sequentialMonteCarlo" : "sequentialFinancial";
            double scalar = find(rows, r.benchmark.equals("parallelMarket") ? "parallelMarket" : seq,
                    "SCALAR", r.size, 1);
            double same = find(rows, r.benchmark.equals("parallelMarket") ? "parallelMarket" : seq,
                    r.mode, r.size, 1);
            var m = r.metrics;
            Object[] fields = {r.benchmark, r.mode, r.size, r.workers, r.ms, r.error,
                    r.size * 1000.0 / r.ms, scalar / r.ms, same / r.ms,
                    m.get("runtime.cpu.utilization"), m.get("runtime.heap.used"), m.get("runtime.process.virtual"),
                    m.get("gc.alloc.rate.norm"), m.get("gc.alloc.rate"), m.get("gc.count"), m.get("gc.time"),
                    m.get("workspace.offheap"), m.get("queue.utilization"), m.get("queue.wait.mean"),
                    m.get("queue.batch.mean"), m.get("queue.batch.max.cumulative"), m.get("queue.delayed"), m.get("queue.rejected")};
            var line = new StringJoiner(",");
            for (Object value : fields) line.add(value == null ? "" : value.toString());
            csv.append(line).append('\n');
            var entry = new LinkedHashMap<String, Object>();
            entry.put("benchmark", r.benchmark); entry.put("mode", r.mode); entry.put("units", r.size);
            entry.put("workers", r.workers); entry.put("millisecondsPerOperation", r.ms);
            entry.put("scoreErrorMs", r.error); entry.put("unitsPerSecond", r.size * 1000.0 / r.ms);
            entry.put("speedupVsScalarSequentialOrMarketScalarOneWorker", scalar / r.ms);
            entry.put("speedupVsSameModeSequentialOrOneWorker", same / r.ms); entry.put("metrics", m);
            exported.add(entry);
        }
        var summary = new LinkedHashMap<String, Object>();
        summary.put("generatedAt", Instant.now().toString());
        summary.put("jdk", System.getProperty("java.version")); summary.put("os", System.getProperty("os.name"));
        summary.put("architecture", System.getProperty("os.arch")); summary.put("logicalProcessors", processors);
        summary.put("osVersion", System.getProperty("os.version"));
        summary.put("javaVm", System.getProperty("java.vm.name"));
        summary.put("processorIdentifier", System.getenv().getOrDefault("PROCESSOR_IDENTIFIER", "unavailable"));
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        summary.put("physicalMemoryBytes", os.getTotalMemorySize());
        summary.put("vectorLanes", VectorBlackScholesEngine.laneCount());
        summary.put("configuration", Map.of("forks", quick ? 1 : 2, "warmupIterations", quick ? 1 : 2,
                "measurementIterations", quick ? 2 : 3, "iterationMillis", quick ? 100 : 300,
                "heap", "256m-512m", "workers", workers, "priceBatch", Week4Benchmarks.PRICE_BATCH,
                "pathBatch", Week4Benchmarks.PATH_BATCH, "tickBatch", Week4Benchmarks.TICK_BATCH, "seed", 42));
        summary.put("numericalValidation", accuracy);
        summary.put("notes", List.of("Financial inputs are identical across configurations. Market generation uses fixed batch seeds.",
                "Monte Carlo parallel streams differ from the sequential stream. Both are checked against Black-Scholes.",
                "Market speedups use one-worker runs as baselines. Other speedups use sequential runs.",
                "CPU is process time divided by elapsed time and logical processors. Heap is sampled at iteration end.",
                "Virtual memory is process committed virtual memory, not RSS. Off-heap workspace excludes JVM overhead.",
                "Queue metrics are iteration deltas except cumulative maximum. Missing metrics do not apply to sequential runs.",
                "JMH score error is the reported confidence interval half-width. Short iterations can have substantial uncertainty."));
        summary.put("measurements", exported);
        Files.createDirectories(Path.of("reports"));
        Files.writeString(Path.of("reports/week4-parallel-benchmark.csv"), csv);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(
                Path.of("reports/week4-performance-summary.json").toFile(), summary);
        System.out.println("Week 4 reports written for " + rows.size() + " configurations.");
    }

    private static double find(List<Row> rows, String name, String mode, int size, int workers) {
        return rows.stream().filter(r -> r.benchmark.equals(name) && r.mode.equals(mode)
                && r.size == size && r.workers == workers).findFirst().orElseThrow().ms;
    }

    private static Map<String, Object> validate() throws Exception {
        int n = 4099;
        double[] spots = new double[n];
        for (int i = 0; i < n; i++) spots[i] = 80 + (i % 257) * .16;
        var scalar = new BatchPricingResult(n);
        var vector = new BatchPricingResult(n);
        FinancialBatchEngine.calculate(spots, 0, n, 100, 1, .05, .2, scalar, FinancialBatchEngine.Mode.SCALAR);
        double max = 0;
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 4, 0)) {
            var result = new ParallelFinancialEngine(pool).calculate(spots, n, 127, 100, 1, .05, .2,
                    vector, FinancialBatchEngine.Mode.VECTOR);
            if (!result.failures().isEmpty()) throw new IllegalStateException("Pricing validation failed");
            double[][] a = {scalar.callPrice, scalar.putPrice, scalar.callDelta, scalar.putDelta, scalar.vega, scalar.callTheta, scalar.putTheta};
            double[][] b = {vector.callPrice, vector.putPrice, vector.callDelta, vector.putDelta, vector.vega, vector.callTheta, vector.putTheta};
            for (int j = 0; j < a.length; j++) for (int i = 0; i < n; i++) max = Math.max(max, Math.abs(a[j][i] - b[j][i]));
            if (!(max < 1e-8)) throw new IllegalStateException("Pricing error " + max);
            var engine = new ParallelMonteCarlo(pool);
            var s = engine.simulate(Week4Benchmarks.INPUTS, ScalarMonteCarlo.Type.CALL, 200003, 10000, 42, ParallelMonteCarlo.Mode.SCALAR);
            var v = engine.simulate(Week4Benchmarks.INPUTS, ScalarMonteCarlo.Type.CALL, 200003, 10000, 42, ParallelMonteCarlo.Mode.VECTOR);
            var sequential = new ScalarMonteCarlo().simulate(Week4Benchmarks.INPUTS, ScalarMonteCarlo.Type.CALL, 200003, 42);
            if (Math.abs(s.price() - v.price()) > 1e-10 || s.absoluteError() > 5 * s.standardError()
                    || Math.abs(sequential.price() - s.theoreticalPrice()) > 5 * sequential.standardError())
                throw new IllegalStateException("Monte Carlo validation failed");
            return Map.of("maximumPricingAbsoluteError", max, "parallelScalarVectorPriceDifference", Math.abs(s.price() - v.price()),
                    "parallelMonteCarlo", s, "sequentialMonteCarlo", sequential);
        }
    }
}
