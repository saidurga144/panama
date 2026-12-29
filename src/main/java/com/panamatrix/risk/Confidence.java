package com.panamatrix.risk;

public enum Confidence {
    P95(95), P99(99);
    private final int percent;
    Confidence(int percent) { this.percent = percent; }
    public int percent() { return percent; }
}
