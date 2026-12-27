package com.panamatrix.marketdata;

import com.panamatrix.pricing.BatchPricingResult;

/** Reusable output for one processing batch. Entries below size() are valid. */
public final class FinancialResultsBuffer {
    public final int[] symbolIds;
    public final long[] timestamps, volumes;
    public final double[] spots;
    public final BatchPricingResult prices;
    int size, rejected;
    long latencyNanos;

    public FinancialResultsBuffer(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        symbolIds = new int[capacity]; timestamps = new long[capacity]; volumes = new long[capacity];
        spots = new double[capacity]; prices = new BatchPricingResult(capacity);
    }

    public int capacity() { return spots.length; }
    public int size() { return size; }
    public int rejected() { return rejected; }
    public long latencyNanos() { return latencyNanos; }
}
