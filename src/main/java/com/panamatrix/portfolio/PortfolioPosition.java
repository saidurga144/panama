package com.panamatrix.portfolio;

/** Quantity is positive. Direction supplies its sign. Entry price is per unit before the multiplier. */
public record PortfolioPosition(Instrument instrument, double quantity, double entryPrice, Direction direction) {
    public enum Direction { LONG, SHORT }
    public PortfolioPosition {
        if (instrument == null || direction == null || !OptionContract.positive(quantity)
                || !Double.isFinite(entryPrice) || entryPrice < 0)
            throw new IllegalArgumentException("Invalid portfolio position");
    }
    public double signedUnits() {
        double units = quantity * instrument.multiplier() * (direction == Direction.LONG ? 1 : -1);
        if (!Double.isFinite(units)) throw new ArithmeticException("Position size overflow");
        return units;
    }
}
