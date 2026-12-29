package com.panamatrix.portfolio;

import com.panamatrix.marketdata.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PortfolioManagerTest {
    static Portfolio sample() {
        var call = Instrument.option("C1", "ACME-C", new OptionContract("ACME", OptionContract.Kind.CALL,
                100, 1, .05, .2, 100));
        var put = Instrument.option("P1", "ACME-P", new OptionContract("ACME", OptionContract.Kind.PUT,
                100, 1, .05, .2, 100));
        return new Portfolio("test", List.of(
                new PortfolioPosition(Instrument.equity("ACME"), 10, 90, PortfolioPosition.Direction.LONG),
                new PortfolioPosition(call, 2, 8, PortfolioPosition.Direction.SHORT),
                new PortfolioPosition(put, 1, 6, PortfolioPosition.Direction.LONG)));
    }

    @Test void valuesAndGreeksMatchIndependentReference() throws Exception {
        var market = new MarketSnapshot(Map.of("ACME", 100.0));
        var manager = new PortfolioManager();
        var r = manager.value(sample(), market);
        double call = 10.45057562, put = 5.57351807, delta = .63683059, vega = 37.52403469;
        assertEquals(1000, r.equityValue(), 1e-10);
        assertEquals(-200 * call + 100 * put, r.optionValue(), 2e-6);
        assertEquals(1000 - 200 * call + 100 * put, r.marketValue(), 2e-6);
        assertEquals(100 - 200 * (call - 8) + 100 * (put - 6), r.unrealizedPnl(), 2e-6);
        assertEquals(10 - 200 * delta + 100 * (delta - 1), r.delta(), 2e-6);
        assertEquals(-100 * vega, r.vega(), 2e-6);
        assertEquals(-200 * -6.41402764 + 100 * -1.65788052, r.theta(), 3e-6);
        try (var pool = new BatchProcessor(Math.min(4, Runtime.getRuntime().availableProcessors()), 2, 0)) {
            var parallel = manager.valueParallel(sample(), market, pool, 1);
            assertEquals(r.marketValue(), parallel.marketValue(), 1e-10);
            assertEquals(r.delta(), parallel.delta(), 1e-10);
            assertEquals(r.positions().size(), parallel.positions().size());
        }
    }

    @Test void validatesInputsAndCopiesIngestedMarketData() {
        assertThrows(IllegalArgumentException.class, () -> new PortfolioPosition(Instrument.equity("A"), -1, 1, PortfolioPosition.Direction.LONG));
        assertThrows(IllegalArgumentException.class, () -> new OptionContract("A", OptionContract.Kind.CALL, 0, 1, .05, .2, 100));
        assertThrows(IllegalArgumentException.class, () -> new PortfolioManager().value(sample(), new MarketSnapshot(Map.of())));
        assertThrows(IllegalArgumentException.class, () -> new MarketSnapshot(Map.of("A", Double.NaN)));
        MarketSnapshot snapshot;
        try (var buffer = new MarketDataBuffer(2)) {
            buffer.append(1, 99, 1, 1, 98, 100);
            buffer.append(1, 100, 1, 2, 99, 101);
            snapshot = MarketSnapshot.from(buffer, id -> "ACME");
        }
        assertEquals(100, snapshot.requirePrice("ACME"));
    }
}
