package com.panamatrix.portfolio;

import java.util.List;

/** Positions are immutable and retain their supplied order. Multiple lots are permitted. */
public record Portfolio(String id, List<PortfolioPosition> positions) {
    public Portfolio {
        id = Instrument.requireText(id, "portfolio id");
        if (positions == null) throw new IllegalArgumentException("Missing positions");
        positions = List.copyOf(positions);
        if (positions.isEmpty()) throw new IllegalArgumentException("Portfolio must contain positions");
    }
}
