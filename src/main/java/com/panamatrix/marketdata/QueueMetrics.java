package com.panamatrix.marketdata;

/** Cumulative pool metrics. Queue depth is sampled at submission. */
public record QueueMetrics(int workers, int queueCapacity, int pendingBatches, int activeWorkers,
        long completedBatches, long failedBatches, long delayedBatches, long rejectedBatches,
        long queueWaitNanos, long processingNanos, long maxProcessingNanos,
        long queueDepthSum, long queueSamples) {
    public double averageQueueUtilization() {
        return queueSamples == 0 ? 0 : (double) queueDepthSum / queueSamples / queueCapacity;
    }
    public double averageProcessingNanos() {
        long count = completedBatches + failedBatches;
        return count == 0 ? 0 : (double) processingNanos / count;
    }
}
