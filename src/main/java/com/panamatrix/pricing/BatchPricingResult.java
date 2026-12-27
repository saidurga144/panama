package com.panamatrix.pricing;

/** Reusable structure-of-arrays output. Only the first requested length is populated. */
public final class BatchPricingResult {
    public final double[] callPrice, putPrice, callDelta, putDelta, vega, callTheta, putTheta;

    public BatchPricingResult(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        callPrice = new double[capacity]; putPrice = new double[capacity];
        callDelta = new double[capacity]; putDelta = new double[capacity]; vega = new double[capacity];
        callTheta = new double[capacity]; putTheta = new double[capacity];
    }

    public int capacity() { return callPrice.length; }

    public void set(int i, BlackScholesResult p, com.panamatrix.greeks.GreeksResult g) {
        callPrice[i] = p.callPrice(); putPrice[i] = p.putPrice();
        callDelta[i] = g.callDelta(); putDelta[i] = g.putDelta(); vega[i] = g.callVega();
        callTheta[i] = g.callTheta(); putTheta[i] = g.putTheta();
    }
}
