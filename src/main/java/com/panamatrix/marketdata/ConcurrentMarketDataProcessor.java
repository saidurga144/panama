package com.panamatrix.marketdata;

import com.panamatrix.pricing.*;

/** Ordered batch processing. Confined input is read on the caller's thread only. */
public final class ConcurrentMarketDataProcessor {
    private final BatchProcessor pool;
    public ConcurrentMarketDataProcessor(BatchProcessor pool) { this.pool = java.util.Objects.requireNonNull(pool); }

    public ProcessingResult process(MarketDataBuffer input, FinancialResultsBuffer out, int batchSize,
            double strike, double years, double rate, double volatility, FinancialBatchEngine.Mode mode)
            throws InterruptedException {
        if (input == null || out == null || input.size() > out.capacity())
            throw new IllegalArgumentException("Invalid input or output capacity");
        validateTerms(batchSize, strike, years, rate, volatility, mode);
        long start = System.nanoTime();
        out.size = 0; out.rejected = 0; out.latencyNanos = 0;
        int count = copyTicks(input, out, 0);
        out.rejected = (int) input.size() - count;
        var execution = new ParallelFinancialEngine(pool).calculate(out.spots, count, batchSize,
                strike, years, rate, volatility, out.prices, mode);
        return finish(out, count, execution, start);
    }

    /** Generate, ingest and price independent batches in worker-owned reusable arenas. */
    public ProcessingResult generateAndProcess(int count, long seed, long startMillis, int batchSize,
            FinancialResultsBuffer out, double strike, double years, double rate, double volatility,
            FinancialBatchEngine.Mode mode) throws InterruptedException {
        if (out == null || count < 0 || count > out.capacity() || startMillis < 0
                || Math.min(count, batchSize) > pool.workspaceCapacity())
            throw new IllegalArgumentException("Invalid output or worker workspace capacity");
        validateTerms(batchSize, strike, years, rate, volatility, mode);
        long start = System.nanoTime();
        out.size = 0; out.rejected = 0; out.latencyNanos = 0;
        var execution = RangeDispatcher.execute(pool, count, batchSize, (from, to, workspace) -> {
            var generator = new MockMarketDataGenerator(mix(seed + from), Math.addExact(startMillis, from), 1000);
            new MarketDataIngestionService().ingestBatch(generator, workspace, to - from);
            int copied = copyTicks(workspace, out, from);
            if (copied != to - from) throw new IllegalStateException("Invalid generated tick");
            FinancialBatchEngine.calculate(out.spots, from, to, strike, years, rate, volatility, out.prices, mode);
        });
        return finish(out, count, execution, start);
    }

    private static int copyTicks(MarketDataBuffer input, FinancialResultsBuffer out, int offset) {
        var reader = input.reader();
        int count = 0;
        while (reader.next()) {
            double spot = reader.price();
            if (!Double.isFinite(spot) || spot <= 0) continue;
            int i = offset + count++;
            out.spots[i] = spot; out.symbolIds[i] = reader.symbolId();
            out.timestamps[i] = reader.timestamp(); out.volumes[i] = reader.volume();
        }
        return count;
    }

    private static ProcessingResult finish(FinancialResultsBuffer out, int count, RangeExecution execution, long start) {
        int read = 0, write = 0;
        for (var failure : execution.failures()) {
            int length = failure.offset() - read;
            move(out, read, write, length);
            write += length;
            read = failure.offset() + failure.length();
        }
        move(out, read, write, count - read);
        write += count - read;
        out.size = write;
        out.rejected += execution.failedUnits();
        out.latencyNanos = System.nanoTime() - start;
        return new ProcessingResult(out.size, out.rejected, execution.failures().size(), out.latencyNanos,
                execution.queue(), execution.failures());
    }

    private static void move(FinancialResultsBuffer out, int from, int to, int length) {
        if (from == to || length == 0) return;
        System.arraycopy(out.spots, from, out.spots, to, length);
        System.arraycopy(out.symbolIds, from, out.symbolIds, to, length);
        System.arraycopy(out.timestamps, from, out.timestamps, to, length);
        System.arraycopy(out.volumes, from, out.volumes, to, length);
        out.prices.copyRange(from, to, length);
    }

    private static void validateTerms(int batchSize, double s, double t, double r, double v, FinancialBatchEngine.Mode mode) {
        if (batchSize <= 0 || mode == null) throw new IllegalArgumentException("Invalid batch size or mode");
        BlackScholesEngine.price(1, s, t, r, v);
    }

    /** SplitMix64 mixing makes batch streams independent of worker scheduling. */
    public static long mix(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }
}
