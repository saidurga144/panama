package com.panamatrix.marketdata;

import com.lmax.disruptor.BlockingWaitStrategy;
import com.lmax.disruptor.EventHandler;
import com.lmax.disruptor.InsufficientCapacityException;
import com.lmax.disruptor.RingBuffer;
import com.lmax.disruptor.TimeoutException;
import com.lmax.disruptor.dsl.Disruptor;
import com.lmax.disruptor.dsl.ProducerType;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Multi-producer, single-consumer market pipeline. The consumer owns its confined arena.
 * Batch callbacks execute on that consumer and must not retain the reusable buffers.
 */
public final class DisruptorMarketProcessor implements AutoCloseable {
    public enum Stage { EVENTS, OFF_HEAP, SCALAR, VECTOR }

    @FunctionalInterface
    public interface BatchConsumer {
        void accept(MarketDataBuffer ticks, FinancialResultsBuffer prices);
    }

    private static final class Event {
        int symbol;
        double price, bid, ask;
        long volume, timestamp, published;
    }

    public record Metrics(long accepted, long processed, long errors, long backpressureRetries,
                          long rejected, long latencyMeanNanos, long p95UpperNanos,
                          long p99UpperNanos, long peakRingUsed, int ringCapacity, long offHeapBytes) {}

    private final Disruptor<Event> disruptor;
    private final RingBuffer<Event> ring;
    private final ReentrantReadWriteLock lifecycle = new ReentrantReadWriteLock();
    private final LongAdder accepted = new LongAdder(), processed = new LongAdder(), errors = new LongAdder(),
            retries = new LongAdder(), rejected = new LongAdder(), latency = new LongAdder();
    private final AtomicLong peakUsed = new AtomicLong();
    private static final LongAdder TOTAL_PROCESSED = new LongAdder();
    private static final AtomicLong FIRST_EVENT = new AtomicLong();
    private final AtomicLongArray histogram = new AtomicLongArray(64);
    private final int capacity, batchSize;
    private final Stage stage;
    private final BatchConsumer consumer;
    private volatile boolean accepting = true;
    private volatile Thread consumerThread;
    private final CountDownLatch started = new CountDownLatch(1);
    private final AtomicReference<Throwable> startupFailure = new AtomicReference<>();

    public DisruptorMarketProcessor(int capacity, int batchSize, Stage stage, BatchConsumer consumer) {
        if (capacity < 2 || (capacity & (capacity - 1)) != 0 || batchSize < 1 || batchSize > capacity
                || stage == null || consumer == null)
            throw new IllegalArgumentException("Ring capacity must be a power of two and batch size must fit");
        this.capacity = capacity;
        this.batchSize = batchSize;
        this.stage = stage;
        this.consumer = consumer;
        disruptor = new Disruptor<>(Event::new, capacity, task -> {
            Thread thread = Thread.ofPlatform().daemon(true).name("market-disruptor").unstarted(task);
            consumerThread = thread;
            return thread;
        }, ProducerType.MULTI, new BlockingWaitStrategy());
        disruptor.handleEventsWith(new Handler());
        ring = disruptor.start();
        boolean interrupted = false;
        while (true) {
            try { started.await(); break; }
            catch (InterruptedException e) { interrupted = true; }
        }
        if (interrupted) Thread.currentThread().interrupt();
        if (startupFailure.get() != null || interrupted) {
            close();
            throw new IllegalStateException("Market consumer startup failed", startupFailure.get());
        }
    }

    private final class Handler implements EventHandler<Event> {
        private MarketDataBuffer ticks;
        private FinancialResultsBuffer prices;
        private long[] published;
        private final MarketFinancialPipeline pipeline = new MarketFinancialPipeline();

        @Override public void onStart() {
            try {
                if (stage != Stage.EVENTS) {
                    ticks = new MarketDataBuffer(batchSize);
                    published = new long[batchSize];
                    if (stage == Stage.SCALAR || stage == Stage.VECTOR)
                        prices = new FinancialResultsBuffer(batchSize);
                }
            } catch (RuntimeException | Error e) {
                startupFailure.set(e);
            } finally {
                started.countDown();
            }
        }

        @Override public void onEvent(Event event, long sequence, boolean endOfBatch) {
            if (startupFailure.get() != null) { errors.increment(); return; }
            if (stage == Stage.EVENTS) {
                try {
                    consumer.accept(null, null);
                    record(event.published);
                } catch (RuntimeException e) { errors.increment(); }
                return;
            }
            try {
                int index = (int) ticks.size();
                ticks.append(event.symbol, event.price, event.volume, event.timestamp, event.bid, event.ask);
                published[index] = event.published;
            } catch (RuntimeException e) {
                errors.increment();
            }
            if (ticks.size() == batchSize || endOfBatch) flush();
        }

        private void flush() {
            int count = (int) ticks.size();
            if (count == 0) return;
            try {
                if (prices != null) {
                    pipeline.process(ticks, prices, 100, 1, .05, .2,
                            stage == Stage.VECTOR ? MarketFinancialPipeline.Mode.VECTOR : MarketFinancialPipeline.Mode.SCALAR);
                    if (prices.size() != count) throw new IllegalStateException("Incomplete pricing batch");
                }
                consumer.accept(ticks, prices);
                for (int i = 0; i < count; i++) record(published[i]);
            } catch (RuntimeException e) {
                errors.add(count);
            } finally {
                ticks.clear();
            }
        }

        @Override public void onShutdown() {
            if (ticks != null) {
                try { flush(); } finally { ticks.close(); }
            }
        }
    }

    private void record(long published) {
        long elapsed = Math.max(1, System.nanoTime() - published);
        latency.add(elapsed);
        histogram.incrementAndGet(64 - Long.numberOfLeadingZeros(elapsed - 1));
        processed.increment();
        FIRST_EVENT.compareAndSet(0, published);
        TOTAL_PROCESSED.increment();
    }

    public static long totalProcessed() { return TOTAL_PROCESSED.sum(); }
    public static double throughputSinceFirstEvent() {
        long start = FIRST_EVENT.get();
        return start == 0 ? 0 : totalProcessed() * 1e9 / Math.max(1, System.nanoTime() - start);
    }

    public boolean publish(MarketTick tick, Duration timeout) {
        if (tick == null) throw new IllegalArgumentException("Tick is required");
        return publish(tick.symbolId(), tick.price(), tick.volume(), tick.timestamp(), tick.bid(), tick.ask(), timeout);
    }

    /** Returns false on timeout or after shutdown. A claimed sequence is always published. */
    public boolean publish(int symbol, double price, long volume, long timestamp, double bid, double ask,
                           Duration timeout) {
        MarketTick.validate(symbol, price, volume, timestamp, bid, ask);
        if (timeout == null || timeout.isNegative()) throw new IllegalArgumentException("Invalid timeout");
        long limit = timeout.toNanos(), start = System.nanoTime();
        while (true) {
            lifecycle.readLock().lock();
            try {
                if (!accepting) { rejected.increment(); return false; }
                try {
                    long sequence = ring.tryNext();
                    try {
                        Event event = ring.get(sequence);
                        event.symbol = symbol; event.price = price; event.volume = volume;
                        event.timestamp = timestamp; event.bid = bid; event.ask = ask;
                        event.published = System.nanoTime();
                    } finally {
                        ring.publish(sequence);
                    }
                    accepted.increment();
                    peakUsed.accumulateAndGet(capacity - ring.remainingCapacity(), Math::max);
                    return true;
                } catch (InsufficientCapacityException full) {
                    retries.increment();
                }
            } finally {
                lifecycle.readLock().unlock();
            }
            if (System.nanoTime() - start >= limit || Thread.currentThread().isInterrupted()) {
                rejected.increment();
                return false;
            }
            LockSupport.parkNanos(Math.min(100_000, limit - (System.nanoTime() - start)));
        }
    }

    private long percentile(int percent) {
        long total = processed.sum(), target = (total * percent + 99) / 100, count = 0;
        if (total == 0) return 0;
        for (int i = 0; i < histogram.length(); i++) {
            count += histogram.get(i);
            if (count >= target) return i >= 63 ? Long.MAX_VALUE : 1L << i;
        }
        return 0;
    }

    public Metrics metrics() {
        long count = processed.sum();
        return new Metrics(accepted.sum(), count, errors.sum(), retries.sum(), rejected.sum(),
                count == 0 ? 0 : latency.sum() / count, percentile(95), percentile(99), peakUsed.get(),
                capacity, stage == Stage.EVENTS ? 0 : (long) batchSize * com.panamatrix.memory.OffHeapMarketBuffer.RECORD_BYTES);
    }

    /** Stop publication, drain accepted events and close the arena on the consumer thread. */
    @Override public void close() {
        if (Thread.currentThread() == consumerThread) throw new IllegalStateException("Consumer cannot close its processor");
        synchronized (this) { closeFromOwner(); }
    }

    private void closeFromOwner() {
        lifecycle.writeLock().lock();
        try {
            if (!accepting) return;
            accepting = false;
        } finally { lifecycle.writeLock().unlock(); }
        try {
            disruptor.shutdown(30, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            disruptor.halt();
            throw new IllegalStateException("Timed out draining market events", e);
        } finally {
            boolean interrupted = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (consumerThread != null && consumerThread.isAlive() && System.nanoTime() < deadline) {
                try { consumerThread.join(Duration.ofNanos(Math.max(1, deadline - System.nanoTime()))); }
                catch (InterruptedException e) { interrupted = true; }
            }
            if (interrupted) Thread.currentThread().interrupt();
            if (consumerThread != null && consumerThread.isAlive())
                throw new IllegalStateException("Market consumer did not stop; its arena remains owned by that thread");
        }
    }
}
