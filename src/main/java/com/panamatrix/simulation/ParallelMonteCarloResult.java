package com.panamatrix.simulation;

/** The interval is the normal approximation using the estimated standard error. */
public record ParallelMonteCarloResult(double price, double standardError, long paths, long seed,
        int batchSize, double theoreticalPrice, double absoluteError, double confidenceLow, double confidenceHigh) {}
