package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.marketdata.*;
import com.panamatrix.greeks.GreeksEngine;
import com.panamatrix.pricing.BlackScholesEngine;
import com.panamatrix.pricing.VectorBlackScholesEngine;
import com.panamatrix.pricing.BatchPricingResult;
import com.sun.management.OperatingSystemMXBean;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** End-to-end diagnostic measurements. Each row is one measured iteration after warmup. */
public final class FinalMarketBenchmark {
    private FinalMarketBenchmark() {}
    private static final int RING = 1024, BATCH = 256;
    private static final String[] MODES = {"direct_vector", "disruptor_events", "disruptor_offheap", "disruptor_vector"};
    private record Sample(double meanNs, long p95Ns, long p99Ns, long ringPeak, long offHeapBytes,
                          long errors, double checksum, String latencyKind) {}

    public static void main(String[] args) throws Exception {
        boolean quick = Arrays.asList(args).contains("--quick");
        int[] sizes = quick ? new int[]{10000, 100000} : new int[]{10000, 100000, 1000000};
        var rows = new ArrayList<Map<String, Object>>();
        var cpu = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        boolean allocation = threads.isThreadAllocatedMemorySupported();
        if (allocation && !threads.isThreadAllocatedMemoryEnabled()) threads.setThreadAllocatedMemoryEnabled(true);
        StringBuilder csv = new StringBuilder("mode,events,iteration,elapsed_ms,events_per_second,mean_latency_ns,p95_latency_ns,p99_latency_ns,latency_kind,cpu_ratio,allocated_bytes_per_second,heap_before_bytes,heap_after_bytes,gc_count,gc_time_ms,offheap_bytes,peak_ring_used,ring_capacity,errors,checksum\n");
        for (int size : sizes) for (String mode : MODES) {
            run(mode, size);
            for (int iteration = 1; iteration <= 2; iteration++) {
                long heapBefore = heap(), gcCount = gcCount(), gcTime = gcTime();
                long allocatedBefore = allocation ? threads.getTotalThreadAllocatedBytes() : -1;
                long cpuBefore = cpu.getProcessCpuTime(), start = System.nanoTime();
                Sample sample = run(mode, size);
                long elapsed = System.nanoTime() - start, cpuAfter = cpu.getProcessCpuTime();
                long allocatedAfter = allocation ? threads.getTotalThreadAllocatedBytes() : -1;
                double ms = elapsed / 1e6, rate = size * 1e9 / elapsed;
                double cpuRatio = (cpuAfter - cpuBefore) / (double) elapsed;
                Double allocRate = allocatedBefore < 0 || allocatedAfter < allocatedBefore ? null
                        : (allocatedAfter - allocatedBefore) * 1e9 / elapsed;
                var row = new LinkedHashMap<String, Object>();
                row.put("mode", mode); row.put("events", size); row.put("iteration", iteration);
                row.put("elapsedMs", ms); row.put("eventsPerSecond", rate);
                row.put("meanLatencyNs", sample.meanNs); row.put("p95LatencyNs", sample.p95Ns);
                row.put("p99LatencyNs", sample.p99Ns); row.put("latencyKind", sample.latencyKind);
                row.put("processCpuRatio", cpuRatio); row.put("allocatedBytesPerSecond", allocRate);
                row.put("heapBeforeBytes", heapBefore); row.put("heapAfterBytes", heap());
                row.put("gcCount", gcCount() - gcCount); row.put("gcTimeMs", gcTime() - gcTime);
                row.put("offHeapBytes", sample.offHeapBytes); row.put("peakRingUsed", sample.ringPeak);
                row.put("ringCapacity", mode.equals("direct_vector") ? 0 : RING);
                row.put("errors", sample.errors); row.put("checksum", sample.checksum);
                rows.add(row);
                Object[] values = {mode, size, iteration, ms, rate, sample.meanNs, sample.p95Ns, sample.p99Ns,
                        sample.latencyKind, cpuRatio, allocRate, heapBefore, row.get("heapAfterBytes"),
                        row.get("gcCount"), row.get("gcTimeMs"), sample.offHeapBytes, sample.ringPeak,
                        row.get("ringCapacity"), sample.errors, sample.checksum};
                var line = new StringJoiner(",");
                for (Object value : values) line.add(value == null ? "" : value.toString());
                csv.append(line).append('\n');
            }
        }
        var report = new LinkedHashMap<String, Object>();
        report.put("generatedAt", Instant.now().toString()); report.put("java", System.getProperty("java.version"));
        report.put("os", System.getProperty("os.name")); report.put("architecture", System.getProperty("os.arch"));
        report.put("processors", Runtime.getRuntime().availableProcessors()); report.put("ringSize", RING);
        report.put("batchSize", BATCH); report.put("warmupIterations", 1); report.put("measurementIterations", 2);
        report.putAll(validateAccuracy()); report.put("rows", rows);
        Files.createDirectories(Path.of("reports"));
        Files.writeString(Path.of("reports/final-market-benchmark.csv"), csv);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(Path.of("reports/final-market-benchmark.json").toFile(), report);
        System.out.println("Wrote reports/final-market-benchmark.csv and .json");
    }

    private static Sample run(String mode, int count) {
        var generator = new MockMarketDataGenerator(42, 1700000000000L, 1000);
        if (mode.equals("direct_vector")) {
            long[] latencies = new long[count], published = new long[BATCH];
            double checksum = 0;
            int offset = 0;
            try (var ticks = new MarketDataBuffer(BATCH)) {
                var prices = new FinancialResultsBuffer(BATCH);
                var pipeline = new MarketFinancialPipeline();
                while (offset < count) {
                    ticks.clear();
                    int n = Math.min(BATCH, count - offset);
                    for (int i = 0; i < n; i++) {
                        var tick = generator.nextTick();
                        published[i] = System.nanoTime();
                        ticks.append(tick);
                    }
                    pipeline.process(ticks, prices, 100, 1, .05, .2, MarketFinancialPipeline.Mode.VECTOR);
                    long end = System.nanoTime();
                    if (prices.size() != n) throw new IllegalStateException("Incomplete direct batch");
                    for (int i = 0; i < n; i++) {
                        latencies[offset + i] = end - published[i];
                        checksum += prices.prices.callPrice[i];
                    }
                    offset += n;
                }
            }
            double mean = Arrays.stream(latencies).average().orElseThrow();
            Arrays.sort(latencies);
            return new Sample(mean, latencies[(int) Math.ceil(count * .95) - 1],
                    latencies[(int) Math.ceil(count * .99) - 1], 0, BATCH * 48L, 0, checksum, "exact_batch_completion");
        }
        var stage = switch (mode) {
            case "disruptor_events" -> DisruptorMarketProcessor.Stage.EVENTS;
            case "disruptor_offheap" -> DisruptorMarketProcessor.Stage.OFF_HEAP;
            case "disruptor_vector" -> DisruptorMarketProcessor.Stage.VECTOR;
            default -> throw new IllegalArgumentException(mode);
        };
        double[] checksum = {0};
        var processor = new DisruptorMarketProcessor(RING, BATCH, stage, (ticks, prices) -> {
            if (prices != null) for (int i = 0; i < prices.size(); i++) checksum[0] += prices.prices.callPrice[i];
        });
        try (processor) {
            for (int i = 0; i < count; i++)
                if (!processor.publish(generator.nextTick(), Duration.ofSeconds(10)))
                    throw new IllegalStateException("Publication timed out");
        }
        var m = processor.metrics();
        if (m.processed() != count || m.errors() != 0 || m.rejected() != 0)
            throw new IllegalStateException("Incomplete ring run: " + m);
        return new Sample(m.latencyMeanNanos(), m.p95UpperNanos(), m.p99UpperNanos(), m.peakRingUsed(),
                m.offHeapBytes(), m.errors(), checksum[0], "log2_upper_bound");
    }

    private static Map<String, Double> validateAccuracy() {
        int n = 257;
        double[] spots = new double[n];
        for (int i = 0; i < n; i++) spots[i] = 50 + i * .5;
        var out = new BatchPricingResult(n);
        VectorBlackScholesEngine.price(spots, n, 100, 1, .05, .2, out);
        double error = 0, greekError = 0;
        for (int i = 0; i < n; i++) {
            var p = BlackScholesEngine.price(spots[i], 100, 1, .05, .2);
            var g = GreeksEngine.calculate(spots[i], 100, 1, .05, .2, p);
            error = Math.max(error, Math.max(Math.abs(p.callPrice() - out.callPrice[i]),
                    Math.abs(p.putPrice() - out.putPrice[i])));
            greekError = Math.max(greekError, Math.max(Math.abs(g.callDelta() - out.callDelta[i]),
                    Math.abs(g.putDelta() - out.putDelta[i])));
            greekError = Math.max(greekError, Math.max(Math.abs(g.gamma() - out.gamma[i]),
                    Math.max(Math.abs(g.callVega() - out.vega[i]), Math.max(Math.abs(g.callTheta() - out.callTheta[i]),
                            Math.abs(g.putTheta() - out.putTheta[i])))));
        }
        if (error > 1e-7 || greekError > 1e-7)
            throw new IllegalStateException("Vector pricing or Greeks accuracy mismatch");
        return Map.of("maxAbsolutePriceError", error, "maxAbsoluteGreekError", greekError);
    }
    private static long heap() { return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(); }
    private static long gcCount() { return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b -> Math.max(0, b.getCollectionCount())).sum(); }
    private static long gcTime() { return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b -> Math.max(0, b.getCollectionTime())).sum(); }
}
