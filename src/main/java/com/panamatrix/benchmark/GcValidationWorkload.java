package com.panamatrix.benchmark;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.marketdata.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

/** Fixed workload for comparing JVM collectors in separate processes. */
public final class GcValidationWorkload {
    private GcValidationWorkload() {}
    public static void main(String[] args) throws Exception {
        int count = args.length > 0 ? Integer.parseInt(args[0]) : 100000;
        int iterations = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        if (count <= 0 || iterations <= 0) throw new IllegalArgumentException("Positive count and iterations required");
        run(Math.min(count, 10000));
        var rows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < iterations; i++) {
            long heapBefore = heap(), gcBefore = gcCount(), start = System.nanoTime();
            var m = run(count);
            long elapsed = System.nanoTime() - start;
            var row = new LinkedHashMap<String, Object>();
            row.put("iteration", i + 1); row.put("events", count); row.put("elapsedMs", elapsed / 1e6);
            row.put("eventsPerSecond", count * 1e9 / elapsed); row.put("meanLatencyNs", m.latencyMeanNanos());
            row.put("p95UpperNs", m.p95UpperNanos()); row.put("p99UpperNs", m.p99UpperNanos());
            row.put("heapBeforeBytes", heapBefore); row.put("heapAfterBytes", heap());
            row.put("gcCount", gcCount() - gcBefore); row.put("errors", m.errors());
            rows.add(row);
        }
        var report = new LinkedHashMap<String, Object>();
        report.put("java", System.getProperty("java.version"));
        report.put("collectors", ManagementFactory.getGarbageCollectorMXBeans().stream().map(b -> b.getName()).toList());
        report.put("rows", rows);
        if (args.length > 2) new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(Path.of(args[2]).toFile(), report);
        else System.out.println(new ObjectMapper().writeValueAsString(report));
    }
    private static DisruptorMarketProcessor.Metrics run(int count) {
        var generator = new MockMarketDataGenerator(42, 1700000000000L, 1000);
        var processor = new DisruptorMarketProcessor(1024, 256, DisruptorMarketProcessor.Stage.VECTOR, (t, p) -> {});
        try (processor) {
            for (int i = 0; i < count; i++)
                if (!processor.publish(generator.nextTick(), Duration.ofSeconds(10)))
                    throw new IllegalStateException("Publication timed out");
        }
        var m = processor.metrics();
        if (m.processed() != count || m.errors() != 0) throw new IllegalStateException("Incomplete workload");
        return m;
    }
    private static long heap() { return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(); }
    private static long gcCount() { return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b -> Math.max(0, b.getCollectionCount())).sum(); }
}
