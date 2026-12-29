# Disruptor market processing

The CLI and benchmark publish seeded market ticks to `DisruptorMarketProcessor`. The processor uses LMAX Disruptor 4.0.0 with a power-of-two ring, reusable primitive event containers, a multi-producer sequencer and a blocking wait strategy. One consumer processes claimed sequences in order. Concurrent producers can publish in a different order from their timestamps.

The consumer owns a confined `MarketDataBuffer` and its arena. It copies event fields into that buffer, prices batches through the existing `MarketFinancialPipeline` and invokes the synchronous callback with reusable results. The pipeline computes Black–Scholes prices and Greeks using the vector kernel. Callbacks must finish before returning and must never retain the buffers or access them from another thread. The consumer closes its arena on shutdown. The existing parallel worker pool remains available for other workloads.

Publication validates input before claiming a sequence. A successful claim is always published. When the ring is full, the producer retries until its timeout or interruption. Closing stops new publications, drains accepted events and joins the consumer. A callback failure counts the affected batch as errors and later events continue. A stalled callback can cause shutdown to time out. In that case the consumer retains ownership of its arena until it exits.

The ring gates slot reuse on consumer progress. A read/write lifecycle lock coordinates publication with shutdown. This lock, retry parking, allocation in the generator, and callback work mean the complete application path has no lock-free guarantee.

## Measurements

The processor exposes accepted, processed, rejected and error counts, retry count, peak sampled ring occupancy, off-heap capacity and publication-to-completion latency. Percentiles use logarithmic buckets and are upper bounds. Batch completion includes callback time. The benchmark also measures process CPU time and JVM-wide thread allocation. See [measured results](FINAL_PERFORMANCE_REPORT.md).

Tests in `DisruptorMarketProcessorTest` exercise concurrent producers, bounded capacity, backpressure, callback failures, scalar agreement, drain and arena cleanup.
