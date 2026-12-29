package com.panamatrix.risk;

/** The same distribution can be measured at either supported confidence level. */
public record RiskResult(String model, int horizonDays, double baseValue,
        LossDistribution.Statistics statistics, LossDistribution distribution) {}
