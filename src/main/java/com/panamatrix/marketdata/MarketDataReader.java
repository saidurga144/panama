package com.panamatrix.marketdata;

import com.panamatrix.memory.OffHeapMarketBuffer;

/** Cursor over a batch. Do not retain it across buffer clear or reuse. */
public final class MarketDataReader {
    private final MarketDataBuffer buffer;
    private final OffHeapMarketBuffer storage;
    private long index = -1;

    MarketDataReader(MarketDataBuffer buffer, OffHeapMarketBuffer storage) {
        this.buffer = buffer;
        this.storage = storage;
    }

    public boolean next() {
        if (index + 1 >= buffer.size()) { index = buffer.size(); return false; }
        index++;
        return true;
    }

    private long current() {
        if (index < 0 || index >= buffer.size()) throw new IllegalStateException("Reader is not on a tick");
        return index;
    }

    public int symbolId() { return storage.symbol(current()); }
    public double price() { return storage.price(current()); }
    public long volume() { return storage.volume(current()); }
    public long timestamp() { return storage.timestamp(current()); }
    public double bid() { return storage.bid(current()); }
    public double ask() { return storage.ask(current()); }
}
