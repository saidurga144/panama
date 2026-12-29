package com.panamatrix.risk;

public record StressTestResult(String scenario, double baselineValue, double stressedValue, double pnl) {}
