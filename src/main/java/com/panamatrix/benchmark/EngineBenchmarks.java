package com.panamatrix.benchmark;

import com.panamatrix.marketdata.*;
import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.*;
import com.panamatrix.simulation.*;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Small reproducible CLI timing harness. Use the JMH profile for rigorous kernel comparisons. */
public final class EngineBenchmarks {
    private EngineBenchmarks() {}
    private static volatile double sink;

    public static Map<String, Object> run(String mode, int units, int warmup, int iterations) {
        if (units < 2 || warmup < 0 || iterations < 1 || iterations > 100 || warmup > 100)
            throw new IllegalArgumentException("Invalid benchmark size or iteration count");
        if (!java.util.Set.of("scalar", "vector", "mc-scalar", "mc-vector", "native", "disruptor", "e2e").contains(mode))
            throw new IllegalArgumentException("Mode must be scalar, vector, mc-scalar, mc-vector, native, disruptor or e2e");
        double[] elapsed = new double[iterations];
        double checksum = 0;
        for (int i = -warmup; i < iterations; i++) {
            long start = System.nanoTime();
            checksum = execute(mode, units);
            long end = System.nanoTime();
            sink = checksum;
            if (i >= 0) elapsed[i] = (end - start) / 1e6;
        }
        double mean = Arrays.stream(elapsed).average().orElseThrow();
        double[] sorted = elapsed.clone();
        Arrays.sort(sorted);
        var result = new LinkedHashMap<String, Object>();
        result.put("mode", mode);
        result.put("workload", mode.equals("native") || mode.startsWith("mc-") ? "Monte Carlo paths"
                : mode.equals("disruptor") || mode.equals("e2e") ? "market ticks" : "option prices and Greeks");
        result.put("units", units); result.put("warmup", warmup); result.put("iterations", iterations);
        result.put("meanMs", mean); result.put("p95Ms", sorted[(int) Math.ceil(iterations * .95) - 1]);
        result.put("p99Ms", sorted[(int) Math.ceil(iterations * .99) - 1]);
        result.put("unitsPerSecond", units * 1000.0 / mean); result.put("checksum", checksum);
        return result;
    }

    private static double execute(String mode, int units) {
        var inputs = new OptionInputs(100, 100, 1, .05, .2);
        if (mode.equals("mc-scalar"))
            return new ScalarMonteCarlo().simulate(inputs, ScalarMonteCarlo.Type.CALL, units, 42).price();
        if (mode.equals("mc-vector"))
            return new VectorMonteCarlo().simulate(inputs, ScalarMonteCarlo.Type.CALL, units, 42).price();
        if (mode.equals("native")) {
            try (var library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath())) {
                return new NativeMonteCarlo(library).simulate(inputs,
                        ScalarMonteCarlo.Type.CALL, units, 42).price();
            }
        }
        if (mode.equals("disruptor") || mode.equals("e2e")) {
            double[] sum = {0};
            var stage = mode.equals("disruptor") ? DisruptorMarketProcessor.Stage.OFF_HEAP
                    : DisruptorMarketProcessor.Stage.VECTOR;
            try (var processor = new DisruptorMarketProcessor(1024, 256, stage, (ticks, prices) -> {
                if (prices != null) for (int i = 0; i < prices.size(); i++) sum[0] += prices.prices.callPrice[i];
                else {
                    var reader = ticks.reader();
                    while (reader.next()) sum[0] += reader.price();
                }
            })) {
                var generator = new MockMarketDataGenerator(42, 1700000000000L, 1000);
                for (int i = 0; i < units; i++)
                    if (!processor.publish(generator.nextTick(), Duration.ofSeconds(10)))
                        throw new IllegalStateException("Market publication timed out");
                processor.close();
                var metrics = processor.metrics();
                if (metrics.errors() != 0 || metrics.processed() != units)
                    throw new IllegalStateException("Market processing incomplete: " + metrics);
            }
            return sum[0];
        }
        double[] spots = new double[units];
        for (int i = 0; i < units; i++) spots[i] = 90 + (i % 201) * .1;
        var out = new BatchPricingResult(units);
        FinancialBatchEngine.calculate(spots, 0, units, 100, 1, .05, .2, out,
                mode.equals("scalar") ? FinancialBatchEngine.Mode.SCALAR : FinancialBatchEngine.Mode.VECTOR);
        double sum = 0;
        for (int i = 0; i < units; i++) sum += out.callPrice[i];
        return sum;
    }
}
