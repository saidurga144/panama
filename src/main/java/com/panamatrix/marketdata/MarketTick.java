package com.panamatrix.marketdata;

/** Object representation for consumers that need one tick at a time. Timestamps are epoch milliseconds. */
public record MarketTick(int symbolId, double price, long volume, long timestamp, double bid, double ask) {
    public MarketTick { validate(symbolId, price, volume, timestamp, bid, ask); }

    public static void validate(int symbolId, double price, long volume, long timestamp, double bid, double ask) {
        if (symbolId < 0 || !Double.isFinite(price) || price <= 0 || volume <= 0 || timestamp < 0
                || !Double.isFinite(bid) || !Double.isFinite(ask) || bid <= 0 || ask < bid)
            throw new IllegalArgumentException("Invalid market tick");
    }
}
