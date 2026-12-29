package com.panamatrix.marketdata;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/** Submits a bounded window of ranges and waits in input order. */
public final class RangeDispatcher {
    @FunctionalInterface public interface RangeTask { void run(int from, int to, MarketDataBuffer workspace) throws Exception; }
    private record Pending(int from, int length, CompletableFuture<Void> future) {}
    private RangeDispatcher() {}

    public static RangeExecution execute(BatchProcessor pool, int total, int batchSize, RangeTask task)
            throws InterruptedException {
        if (pool == null || task == null || total < 0 || batchSize <= 0)
            throw new IllegalArgumentException("Invalid range dispatch arguments");
        long start = System.nanoTime();
        var pending = new ArrayDeque<Pending>();
        var failures = new ArrayList<RangeExecution.Failure>();
        int completed = 0;
        long window = (long) pool.workerCount() + pool.queueCapacity();
        try {
            for (int from = 0; from < total;) {
                int to = from + Math.min(batchSize, total - from);
                int begin = from, end = to;
                var future = pool.<Void>submit(workspace -> { task.run(begin, end, workspace); return null; }, 30_000);
                pending.addLast(new Pending(begin, end - begin, future));
                from = to;
                if (pending.size() >= window) completed += collect(pending, failures);
            }
            while (!pending.isEmpty()) completed += collect(pending, failures);
        } finally {
            // On interruption, no task may keep writing to the caller's output after return.
            for (Pending p : pending) p.future().handle((value, error) -> null).join();
        }
        return new RangeExecution(completed, List.copyOf(failures), System.nanoTime() - start, pool.metrics());
    }

    private static int collect(ArrayDeque<Pending> pending, List<RangeExecution.Failure> failures)
            throws InterruptedException {
        Pending p = pending.getFirst();
        try {
            p.future().get();
            pending.removeFirst();
            return p.length();
        } catch (ExecutionException | CancellationException e) {
            pending.removeFirst();
            Throwable cause = e.getCause() == null ? e : e.getCause();
            failures.add(new RangeExecution.Failure(p.from(), p.length(), cause.toString()));
            return 0;
        }
    }
}
