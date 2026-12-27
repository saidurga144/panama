package com.panamatrix.simulation;

/** Discounted payoff estimate and its estimated standard error. */
public record MonteCarloResult(double price, double standardError, long paths, long seed) {}
