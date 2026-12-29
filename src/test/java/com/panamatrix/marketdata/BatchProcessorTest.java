package com.panamatrix.marketdata;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BatchProcessorTest {
    @Test void boundsQueueAndSurvivesWorkerFailure() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = new BatchProcessor(1, 1, 4)) {
            var first = pool.submit(w -> { started.countDown(); release.await(5, TimeUnit.SECONDS); return 1; }, 1000);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var second = pool.submit(w -> { throw new IllegalStateException("test failure"); }, 1000);
            var rejected = pool.submit(w -> 3, 0);
            assertThrows(CompletionException.class, rejected::join);
            release.countDown();
            assertEquals(1, first.get(5, TimeUnit.SECONDS));
            assertThrows(CompletionException.class, second::join);
            assertEquals(4, pool.submit(w -> 4, 1000).get(5, TimeUnit.SECONDS));
            assertEquals(1, pool.metrics().rejectedBatches());
            assertEquals(1, pool.metrics().failedBatches());
        } finally { release.countDown(); }
    }

    @Test void drainsAndClosesWorkerOwnedArenas() throws Exception {
        var pool = new BatchProcessor(1, 2, 2);
        var future = pool.submit(w -> { w.append(0, 10, 1, 0, 9, 11); return w; }, 1000);
        var workspace = future.get(5, TimeUnit.SECONDS);
        pool.close();
        assertFalse(workspace.isAlive());
        assertThrows(CompletionException.class, () -> pool.submit(w -> 1, 0).join());
    }

    @Test void processesMultipleBatchesAndReusesWorkspaces() throws Exception {
        int workers = Math.min(2, Runtime.getRuntime().availableProcessors());
        try (var pool = new BatchProcessor(workers, 2, 4)) {
            for (int i = 0; i < 100; i++) {
                assertEquals(1, pool.submit(w -> { w.append(0, 10, 1, 0, 9, 11); return w.size(); }, 1000).get());
            }
        }
    }

    @Test void workersOwnIndependentArenas() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(Runtime.getRuntime().availableProcessors() >= 2);
        var ready = new CountDownLatch(2);
        MarketDataBuffer first, second;
        try (var pool = new BatchProcessor(2, 2, 2)) {
            BatchProcessor.Task<MarketDataBuffer> task = w -> {
                w.append(0, 10, 1, 0, 9, 11);
                ready.countDown();
                if (!ready.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Workers did not start");
                return w;
            };
            var a = pool.submit(task, 1000);
            var b = pool.submit(task, 1000);
            first = a.get(5, TimeUnit.SECONDS);
            second = b.get(5, TimeUnit.SECONDS);
            assertNotSame(first, second);
        }
        assertFalse(first.isAlive());
        assertFalse(second.isAlive());
    }
}
