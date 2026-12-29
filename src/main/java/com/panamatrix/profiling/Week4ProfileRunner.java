package com.panamatrix.profiling;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.marketdata.*;
import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.*;
import com.panamatrix.simulation.*;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordingFile;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.lang.management.ManagementFactory;
import com.sun.management.OperatingSystemMXBean;

/** Records representative workloads. Profiling runs are separate from JMH measurements. */
public final class Week4ProfileRunner {
    private static volatile double sink;
    private Week4ProfileRunner() {}

    public static void main(String[] args) throws Exception {
        int seconds = args.length == 0 ? 3 : Integer.parseInt(args[0]);
        if (seconds < 1 || seconds > 60) throw new IllegalArgumentException("Duration must be 1–60 seconds");
        Path profileRoot = Path.of("target", "week4-profiles");
        Files.createDirectories(profileRoot);
        Path dir = Files.createTempDirectory(profileRoot, "run-");
        Files.createDirectories(Path.of("reports"));
        var inputs = new OptionInputs(100, 100, 1, .05, .2);
        int n = 100_000, workers = Math.min(4, Runtime.getRuntime().availableProcessors());
        double[] spots = new double[n];
        for (int i = 0; i < n; i++) spots[i] = 80 + (i % 257) * .16;
        var prices = new BatchPricingResult(n);
        var ticks = new FinancialResultsBuffer(n);
        var cases = new LinkedHashMap<String, Callable<Double>>();
        var scalar = new ScalarMonteCarlo();
        var vector = new VectorMonteCarlo();
        var results = new LinkedHashMap<String, Object>();
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        try (var library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath());
             var pool = new BatchProcessor(workers, workers * 2, 4096)) {
            var nativeEngine = new NativeMonteCarlo(library);
            var financial = new ParallelFinancialEngine(pool);
            var market = new ConcurrentMarketDataProcessor(pool);
            var parallel = new ParallelMonteCarlo(pool);
            cases.put("scalar-monte-carlo", () -> scalar.simulate(inputs, ScalarMonteCarlo.Type.CALL, n, 42).price());
            cases.put("vector-monte-carlo", () -> vector.simulate(inputs, ScalarMonteCarlo.Type.CALL, n, 42).price());
            cases.put("native-monte-carlo", () -> nativeEngine.simulate(inputs, ScalarMonteCarlo.Type.CALL, n, 42).price());
            cases.put("parallel-vector-monte-carlo", () -> parallel.simulate(inputs, ScalarMonteCarlo.Type.CALL,
                    n, 32768, 42, ParallelMonteCarlo.Mode.VECTOR).price());
            cases.put("sequential-vector-pricing", () -> {
                FinancialBatchEngine.calculate(spots, 0, n, 100, 1, .05, .2, prices, FinancialBatchEngine.Mode.VECTOR);
                return prices.callPrice[n - 1];
            });
            cases.put("parallel-vector-pricing", () -> {
                var r = financial.calculate(spots, n, 8192, 100, 1, .05, .2, prices, FinancialBatchEngine.Mode.VECTOR);
                if (!r.failures().isEmpty()) throw new IllegalStateException(r.failures().toString());
                return prices.callPrice[n - 1];
            });
            cases.put("parallel-market", () -> {
                var r = market.generateAndProcess(n, 42, 1700000000000L, 4096, ticks, 100, 1, .05, .2,
                        FinancialBatchEngine.Mode.VECTOR);
                if (r.processed() != n) throw new IllegalStateException(r.toString());
                return ticks.prices.callPrice[n - 1];
            });
            for (var entry : cases.entrySet()) {
                // Warm the workload before recording. Each case uses the same process.
                long warmEnd = System.nanoTime() + 500_000_000L;
                do { sink = entry.getValue().call(); } while (System.nanoTime() < warmEnd);
                Path file = dir.resolve(entry.getKey() + ".jfr");
                long operations = 0, elapsed;
                double cpuRatio;
                try (var recording = new Recording(Configuration.getConfiguration("profile"))) {
                    recording.setName(entry.getKey());
                    recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(10));
                    recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(20));
                    recording.enable("jdk.ObjectAllocationSample");
                    recording.enable("jdk.GCPhasePause");
                    recording.enable("jdk.GCHeapSummary");
                    recording.enable("jdk.ThreadPark").withThreshold(Duration.ofMillis(1));
                    recording.enable("jdk.JavaMonitorEnter").withThreshold(Duration.ofMillis(1));
                    recording.disable("jdk.CPULoad");
                    recording.start();
                    long cpuStart = os.getProcessCpuTime();
                    long start = System.nanoTime(), end = start + seconds * 1_000_000_000L;
                    do { sink = entry.getValue().call(); operations++; } while (System.nanoTime() < end);
                    elapsed = System.nanoTime() - start;
                    long cpuUsed = os.getProcessCpuTime() - cpuStart;
                    recording.stop();
                    recording.dump(file);
                    // Process CPU time remains available on systems without JFR CPU load counters.
                    cpuRatio = (double) cpuUsed / elapsed / os.getAvailableProcessors();
                }
                var report = summarize(file);
                report.put("operations", operations); report.put("elapsedNanos", elapsed);
                report.put("processCpuUtilizationRatio", cpuRatio);
                report.put("checksum", sink); report.put("recording", file.toString());
                results.put(entry.getKey(), report);
                System.out.println("Recorded " + entry.getKey());
            }
            var summary = new LinkedHashMap<String, Object>();
            summary.put("generatedAt", Instant.now().toString()); summary.put("jdk", System.getProperty("java.version"));
            summary.put("os", System.getProperty("os.name")); summary.put("workers", workers);
            summary.put("osVersion", System.getProperty("os.version"));
            summary.put("logicalProcessors", os.getAvailableProcessors()); summary.put("physicalMemoryBytes", os.getTotalMemorySize());
            summary.put("unitsPerOperation", n); summary.put("workerWorkspaceBytes", pool.workspaceBytes());
            summary.put("notes", List.of("JFR profile settings add overhead. Use JMH for performance comparisons.",
                    "Allocation weights are estimates. CPU samples are statistical, and native internals may be opaque.",
                    "Park and monitor events include waits of at least 1 ms on main and financial worker threads. Idle worker waits are included.",
                    "Process CPU utilization is normalized by logical processor count. Heap usage excludes off-heap allocations.",
                    "JFR cannot establish SIMD instruction utilization. Hardware counters were not collected."));
            summary.put("workloads", results);
            new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(Path.of("reports/week4-jfr-summary.json").toFile(), summary);
        }
    }

    private static Map<String, Object> summarize(Path file) throws Exception {
        long samples = 0, nativeSamples = 0, allocation = 0, gc = 0, gcNanos = 0, maxGc = 0,
                heapMax = 0, parks = 0, parkNanos = 0, monitors = 0, monitorNanos = 0;
        long backgroundParks = 0, backgroundMonitors = 0;
        var methods = new HashMap<String, Long>();
        try (var recording = new RecordingFile(file)) {
            while (recording.hasMoreEvents()) {
                var e = recording.readEvent();
                switch (e.getEventType().getName()) {
                    case "jdk.ExecutionSample", "jdk.NativeMethodSample" -> {
                        if (e.getEventType().getName().equals("jdk.ExecutionSample")) samples++; else nativeSamples++;
                        var stack = e.getStackTrace();
                        if (stack != null && !stack.getFrames().isEmpty()) {
                            var method = stack.getFrames().getFirst().getMethod();
                            if (method != null) methods.merge(method.getType().getName() + "." + method.getName(), 1L, Long::sum);
                        }
                    }
                    case "jdk.ObjectAllocationSample" -> allocation += e.getLong("weight");
                    case "jdk.GCPhasePause" -> {
                        long duration = e.getDuration().toNanos(); gc++; gcNanos += duration; maxGc = Math.max(maxGc, duration);
                    }
                    case "jdk.GCHeapSummary" -> heapMax = Math.max(heapMax, e.getLong("heapUsed"));
                    case "jdk.ThreadPark" -> {
                        if (applicationThread(e)) { parks++; parkNanos += e.getDuration().toNanos(); }
                        else backgroundParks++;
                    }
                    case "jdk.JavaMonitorEnter" -> {
                        if (applicationThread(e)) { monitors++; monitorNanos += e.getDuration().toNanos(); }
                        else backgroundMonitors++;
                    }
                    default -> { }
                }
            }
        }
        var top = new LinkedHashMap<String, Long>();
        methods.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey())).limit(12).forEach(e -> top.put(e.getKey(), e.getValue()));
        var out = new LinkedHashMap<String, Object>();
        out.put("executionSamples", samples); out.put("nativeSamples", nativeSamples); out.put("topSampledMethods", top);
        out.put("estimatedAllocatedBytes", allocation); out.put("gcPauseEvents", gc); out.put("gcPauseNanos", gcNanos);
        out.put("maxGcPauseNanos", maxGc); out.put("maxObservedHeapBytes", heapMax);
        out.put("parkEvents", parks); out.put("parkNanos", parkNanos);
        out.put("monitorEnterEvents", monitors); out.put("monitorEnterNanos", monitorNanos);
        out.put("backgroundParkEvents", backgroundParks); out.put("backgroundMonitorEnterEvents", backgroundMonitors);
        return out;
    }

    private static boolean applicationThread(jdk.jfr.consumer.RecordedEvent event) {
        var thread = event.getThread();
        if (thread == null || thread.getJavaName() == null) return false;
        String name = thread.getJavaName();
        return name.equals("main") || name.startsWith("financial-worker-");
    }
}
