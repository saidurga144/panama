package com.panamatrix.marketdata;

import java.util.List;

/** Failures are ordered by input position. Successful ranges retain their original indexes. */
public record RangeExecution(int completedUnits, List<Failure> failures, long elapsedNanos, QueueMetrics queue) {
    public record Failure(int offset, int length, String reason) {}
    public int failedUnits() { return failures.stream().mapToInt(Failure::length).sum(); }
}
