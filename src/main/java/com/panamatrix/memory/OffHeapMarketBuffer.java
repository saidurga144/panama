package com.panamatrix.memory;

import com.panamatrix.marketdata.MarketTick;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.concurrent.atomic.LongAdder;
import static java.lang.foreign.ValueLayout.*;

/** Fixed-width, aligned tick storage. Use and close on the creating thread. */
public final class OffHeapMarketBuffer implements AutoCloseable {
    public static final long RECORD_BYTES = 48;
    private static final LongAdder LIVE_BYTES = new LongAdder();
    private final Arena arena;
    private final MemorySegment memory;
    private final long capacity;

    public OffHeapMarketBuffer(long capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        long bytes = Math.multiplyExact(capacity, RECORD_BYTES);
        this.capacity = capacity;
        arena = Arena.ofConfined();
        try {
            memory = arena.allocate(bytes, 8);
            LIVE_BYTES.add(bytes);
        } catch (OutOfMemoryError e) {
            arena.close();
            throw new IllegalStateException("Unable to allocate " + bytes + " off-heap bytes", e);
        } catch (RuntimeException | Error e) {
            arena.close();
            throw e;
        }
    }

    private long offset(long index) {
        if (index < 0 || index >= capacity) throw new IndexOutOfBoundsException("tick index " + index);
        return index * RECORD_BYTES;
    }

    public void write(long index, int symbol, double price, long volume, long timestamp, double bid, double ask) {
        MarketTick.validate(symbol, price, volume, timestamp, bid, ask);
        long p = offset(index);
        memory.set(JAVA_INT, p, symbol);
        memory.set(JAVA_DOUBLE, p + 8, price);
        memory.set(JAVA_LONG, p + 16, volume);
        memory.set(JAVA_LONG, p + 24, timestamp);
        memory.set(JAVA_DOUBLE, p + 32, bid);
        memory.set(JAVA_DOUBLE, p + 40, ask);
    }

    public int symbol(long i) { return memory.get(JAVA_INT, offset(i)); }
    public double price(long i) { return memory.get(JAVA_DOUBLE, offset(i) + 8); }
    public long volume(long i) { return memory.get(JAVA_LONG, offset(i) + 16); }
    public long timestamp(long i) { return memory.get(JAVA_LONG, offset(i) + 24); }
    public double bid(long i) { return memory.get(JAVA_DOUBLE, offset(i) + 32); }
    public double ask(long i) { return memory.get(JAVA_DOUBLE, offset(i) + 40); }
    public long capacity() { return capacity; }
    public long byteSize() { return memory.byteSize(); }
    public boolean isAlive() { return memory.scope().isAlive(); }
    public static long liveBytes() { return LIVE_BYTES.sum(); }
    @Override public void close() {
        arena.close();
        LIVE_BYTES.add(-memory.byteSize());
    }
}
