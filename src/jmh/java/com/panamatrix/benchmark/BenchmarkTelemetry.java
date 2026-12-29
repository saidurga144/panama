package com.panamatrix.benchmark;

import com.panamatrix.marketdata.BatchProcessor;
import com.panamatrix.marketdata.QueueMetrics;
import com.sun.management.OperatingSystemMXBean;
import org.openjdk.jmh.infra.*;
import org.openjdk.jmh.profile.InternalProfiler;
import org.openjdk.jmh.results.*;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Per-iteration process metrics and cumulative worker-counter deltas. */
public class BenchmarkTelemetry implements InternalProfiler {
    static volatile BatchProcessor pool;
    private final OperatingSystemMXBean os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    private long cpu, time;
    private QueueMetrics before;
    @Override public String getDescription() { return "Process memory, CPU and worker queue metrics"; }
    @Override public void beforeIteration(BenchmarkParams b, IterationParams i) {
        before = pool == null ? null : pool.metrics();
        cpu = os.getProcessCpuTime();
        time = System.nanoTime();
    }
    @Override public Collection<? extends Result> afterIteration(BenchmarkParams b, IterationParams i, IterationResult r) {
        long elapsed = System.nanoTime() - time, used = os.getProcessCpuTime() - cpu;
        var results = new ArrayList<ScalarResult>();
        add(results, "runtime.cpu.utilization", elapsed > 0 ? (double) used / elapsed / os.getAvailableProcessors() : 0, "ratio");
        add(results, "runtime.heap.used", ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(), "bytes");
        add(results, "runtime.process.virtual", os.getCommittedVirtualMemorySize(), "bytes");
        if (pool != null && before != null) {
            var after = pool.metrics();
            long samples = after.queueSamples() - before.queueSamples();
            long completed = after.completedBatches() - before.completedBatches()
                    + after.failedBatches() - before.failedBatches();
            add(results, "queue.utilization", samples == 0 ? 0 : (double) (after.queueDepthSum() - before.queueDepthSum()) / samples / after.queueCapacity(), "ratio");
            add(results, "queue.wait.mean", completed == 0 ? 0 : (double) (after.queueWaitNanos() - before.queueWaitNanos()) / completed, "ns");
            add(results, "queue.batch.mean", completed == 0 ? 0 : (double) (after.processingNanos() - before.processingNanos()) / completed, "ns");
            add(results, "queue.batch.max.cumulative", after.maxProcessingNanos(), "ns");
            add(results, "queue.delayed", after.delayedBatches() - before.delayedBatches(), "batches");
            add(results, "queue.rejected", after.rejectedBatches() - before.rejectedBatches(), "batches");
            add(results, "workspace.offheap", pool.workspaceBytes(), "bytes");
        }
        return results;
    }
    private static void add(List<ScalarResult> list, String label, double value, String unit) {
        list.add(new ScalarResult(label, value, unit, AggregationPolicy.AVG));
    }
}
