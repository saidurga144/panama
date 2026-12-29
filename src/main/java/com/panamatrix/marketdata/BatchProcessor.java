package com.panamatrix.marketdata;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Bounded FIFO dispatcher. Each worker owns and closes its optional confined tick workspace. */
public final class BatchProcessor implements AutoCloseable {
    @FunctionalInterface public interface Task<T> { T run(MarketDataBuffer workspace) throws Exception; }
    private record Work<T>(Task<T> task, CompletableFuture<T> future, long submitted) {}
    private final ArrayBlockingQueue<Work<?>> queue;
    private final List<Thread> workers = new ArrayList<>();
    private final Object lifecycle = new Object();
    private final int capacity, workspaceTicks;
    private volatile boolean accepting = true;
    private final AtomicInteger active = new AtomicInteger();
    private final LongAdder completed = new LongAdder(), failed = new LongAdder(), delayed = new LongAdder(),
            rejected = new LongAdder(), waiting = new LongAdder(), processing = new LongAdder(),
            depthSum = new LongAdder(), samples = new LongAdder();
    private final AtomicLong maxProcessing = new AtomicLong();

    public BatchProcessor(int workerCount, int queueCapacity, int workspaceTicks) {
        if (workerCount < 1 || workerCount > Runtime.getRuntime().availableProcessors()
                || queueCapacity < 1 || workspaceTicks < 0)
            throw new IllegalArgumentException("Invalid worker, queue or workspace capacity");
        this.capacity = queueCapacity;
        this.workspaceTicks = workspaceTicks;
        queue = new ArrayBlockingQueue<>(queueCapacity);
        var ready = new CountDownLatch(workerCount);
        var startupFailure = new AtomicReference<Throwable>();
        for (int i = 0; i < workerCount; i++) {
            workers.add(Thread.ofPlatform().name("financial-worker-" + i)
                    .unstarted(() -> workerLoop(ready, startupFailure)));
        }
        workers.forEach(Thread::start);
        try {
            ready.await();
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted starting workers", e);
        }
        if (startupFailure.get() != null) {
            close();
            throw new IllegalStateException("Worker workspace allocation failed", startupFailure.get());
        }
    }

    private void workerLoop(CountDownLatch ready, AtomicReference<Throwable> failure) {
        MarketDataBuffer workspace = null;
        try {
            if (workspaceTicks > 0) workspace = new MarketDataBuffer(workspaceTicks);
        } catch (Throwable e) {
            failure.compareAndSet(null, e);
            return;
        } finally {
            ready.countDown();
        }
        try {
            while (accepting || !queue.isEmpty()) {
                Work<?> work;
                try { work = queue.poll(25, TimeUnit.MILLISECONDS); }
                catch (InterruptedException e) { continue; }
                if (work != null) execute(work, workspace);
            }
        } finally {
            if (workspace != null) workspace.close();
        }
    }

    private <T> void execute(Work<T> work, MarketDataBuffer workspace) {
        if (work.future().isCancelled()) return;
        active.incrementAndGet();
        long start = System.nanoTime();
        waiting.add(start - work.submitted());
        T result = null;
        Throwable error = null;
        try {
            if (workspace != null) workspace.clear();
            result = work.task().run(workspace);
            completed.increment();
        } catch (Throwable e) {
            failed.increment();
            error = e;
        } finally {
            if (workspace != null) workspace.clear();
            long elapsed = System.nanoTime() - start;
            processing.add(elapsed);
            maxProcessing.accumulateAndGet(elapsed, Math::max);
            active.decrementAndGet();
        }
        if (error == null) work.future().complete(result);
        else work.future().completeExceptionally(error);
    }

    /** Wait up to timeoutMillis for queue space. A rejected future completes exceptionally. */
    public <T> CompletableFuture<T> submit(Task<T> task, long timeoutMillis) throws InterruptedException {
        if (task == null || timeoutMillis < 0) throw new IllegalArgumentException("Invalid task or timeout");
        var future = new CompletableFuture<T>();
        var work = new Work<>(task, future, System.nanoTime());
        synchronized (lifecycle) {
            if (!accepting) return reject(future, "Processor is closed");
            if (!queue.offer(work)) {
                delayed.increment();
                if (!queue.offer(work, timeoutMillis, TimeUnit.MILLISECONDS))
                    return reject(future, "Batch queue is full");
            }
            depthSum.add(queue.size());
            samples.increment();
        }
        return future;
    }

    private <T> CompletableFuture<T> reject(CompletableFuture<T> future, String reason) {
        rejected.increment();
        future.completeExceptionally(new RejectedExecutionException(reason));
        return future;
    }

    public int workerCount() { return workers.size(); }
    public int queueCapacity() { return capacity; }
    public int workspaceCapacity() { return workspaceTicks; }
    public long workspaceBytes() {
        return Math.multiplyExact(Math.multiplyExact((long) workers.size(), workspaceTicks),
                com.panamatrix.memory.OffHeapMarketBuffer.RECORD_BYTES);
    }
    public QueueMetrics metrics() {
        return new QueueMetrics(workers.size(), capacity, queue.size(), active.get(), completed.sum(), failed.sum(),
                delayed.sum(), rejected.sum(), waiting.sum(), processing.sum(), maxProcessing.get(), depthSum.sum(), samples.sum());
    }

    /** Stop accepting work, drain accepted tasks and close workspaces on their owning threads. */
    @Override public void close() {
        if (workers.contains(Thread.currentThread())) throw new IllegalStateException("Worker cannot close its own pool");
        synchronized (lifecycle) { accepting = false; }
        boolean interrupted = false;
        for (Thread worker : workers) {
            while (worker.isAlive()) {
                try { worker.join(); }
                catch (InterruptedException e) { interrupted = true; }
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
