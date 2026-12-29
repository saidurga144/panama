package com.panamatrix.risk;

import java.util.Arrays;

/** Positive values are losses. Stores an immutable sorted empirical distribution. */
public final class LossDistribution {
    public record Statistics(int observations, Confidence confidence, double valueAtRisk,
            double expectedShortfall, double meanLoss, double worstLoss, double tailObservations) {}
    private final double[] sorted;
    public LossDistribution(double[] losses) {
        if (losses == null || losses.length == 0) throw new IllegalArgumentException("Losses are required");
        sorted = losses.clone();
        for (double loss : sorted) if (!Double.isFinite(loss)) throw new IllegalArgumentException("Non-finite loss");
        Arrays.sort(sorted);
    }
    public double[] sortedLosses() { return sorted.clone(); }
    public Statistics measure(Confidence confidence) {
        if (confidence == null) throw new IllegalArgumentException("Confidence is required");
        int n = sorted.length;
        int rank = (int) (((long) confidence.percent() * n + 99) / 100);
        double tail = (100 - confidence.percent()) * (double) n / 100;
        int whole = (int) Math.floor(tail);
        double fraction = tail - whole, tailMean = 0, mean = 0;
        // Weighted averages avoid overflowing a sum of large finite observations.
        for (double loss : sorted) mean += loss / n;
        for (int i = 0; i < whole; i++) tailMean += sorted[n - 1 - i] / tail;
        if (fraction > 0) tailMean += sorted[n - 1 - whole] * (fraction / tail);
        if (!Double.isFinite(mean) || !Double.isFinite(tailMean)) throw new ArithmeticException("Risk statistic overflow");
        return new Statistics(n, confidence, sorted[rank - 1], tailMean, mean, sorted[n - 1], tail);
    }
}
