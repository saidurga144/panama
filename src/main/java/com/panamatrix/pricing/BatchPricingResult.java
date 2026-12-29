package com.panamatrix.pricing;

/** Reusable structure-of-arrays output. Only the first requested length is populated. */
public final class BatchPricingResult {
    public final double[] callPrice, putPrice, callDelta, putDelta, gamma, vega, callTheta, putTheta;

    public BatchPricingResult(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        callPrice = new double[capacity]; putPrice = new double[capacity];
        callDelta = new double[capacity]; putDelta = new double[capacity]; gamma = new double[capacity]; vega = new double[capacity];
        callTheta = new double[capacity]; putTheta = new double[capacity];
    }

    public int capacity() { return callPrice.length; }

    public void copyRange(int from, int to, int length) {
        System.arraycopy(callPrice, from, callPrice, to, length);
        System.arraycopy(putPrice, from, putPrice, to, length);
        System.arraycopy(callDelta, from, callDelta, to, length);
        System.arraycopy(putDelta, from, putDelta, to, length);
        System.arraycopy(gamma, from, gamma, to, length);
        System.arraycopy(vega, from, vega, to, length);
        System.arraycopy(callTheta, from, callTheta, to, length);
        System.arraycopy(putTheta, from, putTheta, to, length);
    }

    public void set(int i, BlackScholesResult p, com.panamatrix.greeks.GreeksResult g) {
        callPrice[i] = p.callPrice(); putPrice[i] = p.putPrice();
        callDelta[i] = g.callDelta(); putDelta[i] = g.putDelta(); gamma[i] = g.gamma(); vega[i] = g.callVega();
        callTheta[i] = g.callTheta(); putTheta[i] = g.putTheta();
    }
}
