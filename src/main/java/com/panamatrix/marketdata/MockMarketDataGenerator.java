package com.panamatrix.marketdata;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;

/** Seeded synthetic ticks with independent evolving prices per symbol. */
public final class MockMarketDataGenerator {
    private static final String[] SYMBOLS = {"AAPL", "MSFT", "GOOG", "TSLA", "NVDA"};
    private final double[] prices = {190, 420, 165, 240, 125};
    private final SplittableRandom random;
    private final long startMillis;
    private final int ticksPerSecond;
    private long sequence;
    private long paceStart = Long.MIN_VALUE, paceSequence;
    private int symbol;
    private double price, bid, ask;
    private long volume, timestamp;

    public MockMarketDataGenerator(long seed, long startMillis, int ticksPerSecond) {
        if (startMillis < 0 || ticksPerSecond <= 0) throw new IllegalArgumentException("Invalid start or speed");
        this.random = new SplittableRandom(seed);
        this.startMillis = startMillis;
        this.ticksPerSecond = ticksPerSecond;
    }

    public static String symbolName(int id) { return SYMBOLS[id]; }

    private void advance() {
        symbol = random.nextInt(SYMBOLS.length);
        price = prices[symbol] *= Math.exp(0.0004 * random.nextGaussian());
        volume = random.nextLong(100, 5001);
        double halfSpread = Math.max(0.005, price * 0.0001);
        bid = price - halfSpread;
        ask = price + halfSpread;
        timestamp = Math.addExact(startMillis, (long) (sequence * 1000.0 / ticksPerSecond));
        sequence++;
    }

    public MarketTick nextTick() {
        advance();
        return new MarketTick(symbol, price, volume, timestamp, bid, ask);
    }

    public void writeNext(MarketDataBuffer buffer) {
        if (buffer.remaining() == 0) throw new java.nio.BufferOverflowException();
        advance();
        buffer.append(symbol, price, volume, timestamp, bid, ask);
    }

    /** Pace continuous generation using a monotonic clock. */
    public void writeNextPaced(MarketDataBuffer buffer) throws InterruptedException {
        if (buffer.remaining() == 0) throw new java.nio.BufferOverflowException();
        if (paceStart == Long.MIN_VALUE) { paceStart = System.nanoTime(); paceSequence = sequence; }
        long due = paceStart + (long) ((sequence - paceSequence) * (1_000_000_000.0 / ticksPerSecond));
        long delay = due - System.nanoTime();
        if (delay > 0) TimeUnit.NANOSECONDS.sleep(delay);
        writeNext(buffer);
    }
}
