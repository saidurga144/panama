package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.simulation.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Same-seed end-to-end Monte Carlo comparison including random generation and payoffs. */
public final class FinalKernelBenchmark {
    private FinalKernelBenchmark() {}
    private static volatile double sink;
    public static void main(String[] args) throws Exception {
        var inputs = new OptionInputs(100, 100, 1, .05, .2);
        var type = ScalarMonteCarlo.Type.CALL;
        var rows = new ArrayList<Map<String, Object>>();
        var csv = new StringBuilder("mode,paths,iteration,elapsed_ms,paths_per_second,speedup_vs_scalar,price,standard_error,absolute_error_vs_scalar,algorithm_scratch_bytes,heap_used_bytes\n");
        try (var library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath())) {
            var scalar = new ScalarMonteCarlo();
            var vector = new VectorMonteCarlo();
            var nativeEngine = new NativeMonteCarlo(library);
            for (int paths : new int[]{100000, 1000000}) {
                double reference = scalar.simulate(inputs, type, paths, 42).price();
                double scalarMean = 0;
                for (String mode : new String[]{"scalar", "vector", "native"}) {
                    double[] times = new double[3];
                    var results = new MonteCarloResult[3];
                    var heaps = new long[3];
                    for (int iteration = -2; iteration < 3; iteration++) {
                        long start = System.nanoTime();
                        var result = switch (mode) {
                            case "scalar" -> scalar.simulate(inputs, type, paths, 42);
                            case "vector" -> vector.simulate(inputs, type, paths, 42);
                            default -> nativeEngine.simulate(inputs, type, paths, 42);
                        };
                        double ms = (System.nanoTime() - start) / 1e6;
                        sink = result.price();
                        if (Math.abs(result.price() - reference) > 1e-9)
                            throw new IllegalStateException("Monte Carlo accuracy mismatch");
                        if (iteration >= 0) {
                            times[iteration] = ms; results[iteration] = result;
                            heaps[iteration] = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
                        }
                    }
                    double mean = Arrays.stream(times).average().orElseThrow();
                    if (mode.equals("scalar")) scalarMean = mean;
                    long scratch = mode.equals("vector") ? VectorMonteCarlo.scratchBytes()
                            : mode.equals("native") ? NativeMonteCarlo.scratchBytes() : 0;
                    for (int i = 0; i < times.length; i++) {
                        var row = new LinkedHashMap<String, Object>();
                        double error = Math.abs(results[i].price() - reference);
                        row.put("mode", mode); row.put("paths", paths); row.put("iteration", i + 1);
                        row.put("elapsedMs", times[i]); row.put("pathsPerSecond", paths * 1000 / times[i]);
                        row.put("speedupVsScalar", scalarMean / mean); row.put("price", results[i].price());
                        row.put("standardError", results[i].standardError()); row.put("absoluteErrorVsScalar", error);
                        row.put("algorithmScratchBytes", scratch); row.put("heapUsedBytes", heaps[i]); rows.add(row);
                        csv.append(mode).append(',').append(paths).append(',').append(i + 1).append(',')
                                .append(times[i]).append(',').append(paths * 1000 / times[i]).append(',')
                                .append(scalarMean / mean).append(',').append(results[i].price()).append(',')
                                .append(results[i].standardError()).append(',').append(error).append(',')
                                .append(scratch).append(',').append(heaps[i]).append('\n');
                    }
                }
            }
        }
        var report = new LinkedHashMap<String, Object>();
        report.put("generatedAt", Instant.now().toString()); report.put("java", System.getProperty("java.version"));
        report.put("warmups", 2); report.put("measurements", 3); report.put("seed", 42); report.put("rows", rows);
        Files.createDirectories(Path.of("reports"));
        Files.writeString(Path.of("reports/final-kernel-benchmark.csv"), csv);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(Path.of("reports/final-kernel-benchmark.json").toFile(), report);
        System.out.println("Wrote reports/final-kernel-benchmark.csv and .json");
    }
}
