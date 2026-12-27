package com.panamatrix.benchmark;

import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.simulation.*;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Runs comparable JMH workloads and writes a derived CSV. */
public final class BenchmarkRunner {
    private BenchmarkRunner() {}

    public static void main(String[] args) throws Exception {
        var arguments = Arrays.asList(args);
        boolean quick = arguments.contains("--quick");
        boolean javaOnly = arguments.contains("--java-only");
        Files.createDirectories(Path.of("reports"));
        Path libraryPath = NativeMathLibrary.defaultLibraryPath();
        if (!javaOnly && !Files.isRegularFile(libraryPath))
            throw new IllegalStateException("Build the native library first: " + libraryPath);
        String benchmarks = javaOnly ? "ScalarBenchmark|VectorBenchmark"
                : "ScalarBenchmark|VectorBenchmark|NativeBenchmark";
        Options options = new OptionsBuilder()
                .include("com[.]panamatrix[.]benchmark[.](" + benchmarks + ")[.]monteCarlo")
                .jvmArgsAppend("--add-modules=jdk.incubator.vector", "--enable-native-access=ALL-UNNAMED",
                        "-Dengine.native.library=" + libraryPath)
                .forks(quick ? 1 : 2)
                .warmupIterations(quick ? 1 : 3)
                .measurementIterations(quick ? 1 : 5)
                .warmupTime(TimeValue.milliseconds(quick ? 200 : 1000))
                .measurementTime(TimeValue.milliseconds(quick ? 200 : 1000))
                .addProfiler(GCProfiler.class)
                .shouldFailOnError(true)
                .resultFormat(ResultFormatType.CSV)
                .result("reports/week2-jmh.csv")
                .build();
        Map<Long, RunResult> scalar = new HashMap<>(), vector = new HashMap<>(), nativeResults = new HashMap<>();
        for (RunResult result : new Runner(options).run()) {
            long paths = Long.parseLong(result.getParams().getParam("paths"));
            String name = result.getParams().getBenchmark();
            if (name.contains("ScalarBenchmark")) scalar.put(paths, result);
            else if (name.contains("VectorBenchmark")) vector.put(paths, result);
            else if (name.contains("NativeBenchmark")) nativeResults.put(paths, result);
        }
        if (scalar.isEmpty()) throw new IllegalStateException("No scalar results");
        var reports = new ArrayList<PerformanceReport>();
        var inputs = new OptionInputs(100, 100, 1, 0.05, 0.20);
        var type = ScalarMonteCarlo.Type.CALL;
        try (NativeMathLibrary library = javaOnly ? null : new NativeMathLibrary(libraryPath)) {
            for (long paths : scalar.keySet().stream().sorted().toList()) {
                RunResult s = scalar.get(paths), v = vector.get(paths), n = nativeResults.get(paths);
                if (v == null || (!javaOnly && n == null))
                    throw new IllegalStateException("Missing benchmark result for " + paths);
                var a = new ScalarMonteCarlo().simulate(inputs, type, paths, 42);
                var b = new VectorMonteCarlo().simulate(inputs, type, paths, 42);
                var c = javaOnly ? null : new NativeMonteCarlo(library).simulate(inputs, type, paths, 42);
                reports.add(new PerformanceReport(paths, s.getPrimaryResult().getScore(),
                        v.getPrimaryResult().getScore(), n == null ? Double.NaN : n.getPrimaryResult().getScore(),
                        Math.abs(a.price() - b.price()), Math.abs(a.standardError() - b.standardError()),
                        c == null ? Double.NaN : Math.abs(a.price() - c.price()),
                        c == null ? Double.NaN : Math.abs(a.standardError() - c.standardError()),
                        allocation(s), allocation(v), n == null ? Double.NaN : allocation(n)));
            }
        }
        PerformanceReport.writeCsv(Path.of("reports/week2-benchmark.csv"), reports);
        System.out.println("Comparison written to reports/week2-benchmark.csv");
    }

    private static double allocation(RunResult result) {
        var metric = result.getSecondaryResults().get("gc.alloc.rate.norm");
        return metric == null ? Double.NaN : metric.getScore();
    }
}
