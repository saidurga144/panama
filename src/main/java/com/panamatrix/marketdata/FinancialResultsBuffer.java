package com.panamatrix.marketdata;

import com.panamatrix.pricing.BatchPricingResult;
import com.panamatrix.pricing.FloatVectorBlackScholesEngine;

/** Reusable output for one processing batch. Entries below size() are valid. */
public final class FinancialResultsBuffer {
    public final int[] symbolIds;
    public final long[] timestamps, volumes;
    public final double[] spots;
    public final BatchPricingResult prices;
    int size, rejected;
    long latencyNanos;
    private FloatVectorBlackScholesEngine.Workspace floatWorkspace;

    public FinancialResultsBuffer(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        symbolIds = new int[capacity]; timestamps = new long[capacity]; volumes = new long[capacity];
        spots = new double[capacity]; prices = new BatchPricingResult(capacity);
    }

    public int capacity() { return spots.length; }
    public int size() { return size; }
    public int rejected() { return rejected; }
    public long latencyNanos() { return latencyNanos; }
    FloatVectorBlackScholesEngine.Workspace floatWorkspace() {
        if (floatWorkspace == null) floatWorkspace = new FloatVectorBlackScholesEngine.Workspace(capacity());
        return floatWorkspace;
    }
}
