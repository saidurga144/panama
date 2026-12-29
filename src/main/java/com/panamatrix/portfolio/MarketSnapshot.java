package com.panamatrix.portfolio;

import com.panamatrix.marketdata.MarketDataBuffer;
import java.util.*;
import java.util.function.IntFunction;

/** Immutable underlying prices. The ingestion adapter copies data on the buffer's owning thread. */
public record MarketSnapshot(Map<String, Double> prices) {
    public MarketSnapshot {
        if (prices == null) throw new IllegalArgumentException("Missing market prices");
        var copy = new TreeMap<String, Double>();
        prices.forEach((symbol, price) -> {
            Instrument.requireText(symbol, "market symbol");
            if (price == null || !OptionContract.positive(price)) throw new IllegalArgumentException("Invalid price for " + symbol);
            copy.put(symbol, price);
        });
        prices = Collections.unmodifiableMap(copy);
    }
    public double requirePrice(String symbol) {
        Double price = prices.get(symbol);
        if (price == null) throw new IllegalArgumentException("Missing market data for " + symbol);
        return price;
    }
    /** The last tick in buffer order wins for each mapped symbol. */
    public static MarketSnapshot from(MarketDataBuffer buffer, IntFunction<String> symbolForId) {
        Objects.requireNonNull(buffer); Objects.requireNonNull(symbolForId);
        var prices = new TreeMap<String, Double>();
        var reader = buffer.reader();
        while (reader.next()) prices.put(Instrument.requireText(symbolForId.apply(reader.symbolId()), "mapped symbol"), reader.price());
        return new MarketSnapshot(prices);
    }
}
