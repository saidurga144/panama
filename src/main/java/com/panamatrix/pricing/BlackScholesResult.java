package com.panamatrix.pricing;

/** European prices and intermediate terms. d1 and d2 are undefined at deterministic boundaries. */
public record BlackScholesResult(double callPrice, double putPrice, double discountFactor, double d1, double d2) {}
