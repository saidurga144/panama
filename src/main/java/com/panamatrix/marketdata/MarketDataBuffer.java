package com.panamatrix.marketdata;

import com.panamatrix.memory.OffHeapMarketBuffer;
import java.nio.BufferOverflowException;

/** Reusable append-only batch until clear. Clearing resets the logical size. */
public final class MarketDataBuffer implements AutoCloseable {
    private final OffHeapMarketBuffer storage;
    private long size;

    public MarketDataBuffer(long capacity) { storage = new OffHeapMarketBuffer(capacity); }
    public long size() { return size; }
    public long capacity() { return storage.capacity(); }
    public long remaining() { return capacity() - size; }
    public long byteSize() { return storage.byteSize(); }
    public double utilization() { return (double) size / capacity(); }
    public boolean isAlive() { return storage.isAlive(); }

    public void append(int symbol, double price, long volume, long timestamp, double bid, double ask) {
        if (remaining() == 0) throw new BufferOverflowException();
        storage.write(size, symbol, price, volume, timestamp, bid, ask);
        size++;
    }

    public void append(MarketTick tick) {
        append(tick.symbolId(), tick.price(), tick.volume(), tick.timestamp(), tick.bid(), tick.ask());
    }

    public void clear() { size = 0; }
    public MarketDataReader reader() { return new MarketDataReader(this, storage); }
    @Override public void close() { storage.close(); }
}
