package com.panamatrix.marketdata;

import java.util.List;

public record ProcessingResult(int processed, int rejected, int failedBatches, long latencyNanos,
                               QueueMetrics queue, List<RangeExecution.Failure> failures) {}
