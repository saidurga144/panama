# Week 4 — Parallel financial processing

## Baseline audit

The existing Java 25 Maven project contains scalar, SIMD and native Monte Carlo engines, Black–Scholes pricing and Greeks, and a reusable off-heap market-data pipeline. The native DLL was present and its tests ran. Maven 3.10.3 and Temurin 25.0.5.1 were used on Windows 11 amd64.

The initial suite passed 24 tests with no failures or skips. Existing JMH financial and Monte Carlo workloads completed. `reports/week4-baseline.csv` records their measurements. The baseline uses one fork, two 500 ms warmups and three 500 ms measurements. It is a short baseline with substantial uncertainty for some cases. GC profiler allocation is Java heap allocation, and known off-heap bytes cover explicit workload buffers only. Process RSS was not measured.

Existing market buffers use confined arenas. They remain on their creating thread. The parallel implementation uses primitive snapshots and disjoint output ranges, with worker-owned confined buffers for ingestion. The existing scalar, vector and native engines remain available.

## Reproducing the baseline

Build the native DLL with `& .\native\build.ps1`, set JDK 25 as `JAVA_HOME`, then run `& .\scripts\record-week4-baseline.ps1`. The script runs the existing JMH workloads and writes the baseline CSV.

## Parallel architecture

`BatchProcessor` owns a fixed number of platform threads and a bounded FIFO queue. The worker count cannot exceed the JVM's available processor count. Each worker optionally allocates one confined `MarketDataBuffer` on its own thread and reuses it between tasks. The worker closes it on exit. Pricing and simulation tasks use no off-heap workspace.

`RangeDispatcher` limits outstanding futures to the worker count plus queue capacity. It collects in input order and reports failures with their original offsets. On interruption it waits for submitted tasks to finish before returning, so caller-owned output is no longer being written. A failed range is excluded when market results are compacted. Direct pricing output retains the original indices.

`ParallelFinancialEngine` uses the same `FinancialBatchEngine` scalar or vector kernel as sequential execution. Workers write disjoint ranges of reusable output arrays. `ConcurrentMarketDataProcessor` can read a caller-owned confined buffer on the caller's thread into primitive arrays, or generate ticks directly in worker-owned buffers. Generated batches have deterministic seeds derived from their offsets. Changing the batch size changes the generated stream.

## Backpressure and lifecycle

Submission first attempts an immediate queue offer. A full queue increments the delayed counter and waits up to the caller's timeout. A timeout or closed processor returns an exceptionally completed future and increments the rejection counter. Task failures are captured in their futures, and workers continue processing. Closing stops submissions, drains accepted work and joins workers. A task that never returns can therefore delay shutdown indefinitely.

Queue metrics include sampled depth, pending and active batches, cumulative wait and processing time, maximum processing time, and delayed, rejected and failed counts. Queue utilization is sampled at submission and can differ from time-weighted utilization. Queue wait includes time spent waiting to submit. The reported queue maximum is cumulative for the pool's lifetime.

## Memory ownership

Confined arenas never cross threads. Input snapshots and result arrays are ordinary Java arrays, with disjoint output ranges assigned to workers. A worker-owned arena is preferred over a shared arena because the generated ingestion path only needs local scratch storage. This trades a primitive copy for caller-provided confined input against simpler ownership. Explicit workspace bytes cover tick records only and exclude JVM overhead. Allocation size multiplication is checked, failed allocation closes the arena, and capacity checks reject out-of-range writes.

## Monte Carlo

`ParallelMonteCarlo` derives a deterministic seed for each batch from the supplied seed and batch index. The same seed and batch size produce the same result regardless of worker scheduling. Each batch uses the existing scalar or vector simulation. Partial means and variances are merged in index order using the parallel variance formula. The reported interval is the approximate normal 95% interval, using 1.96 times the estimated standard error. Different batch sizes produce different random streams. Sequential and parallel streams differ, so both are checked against the analytic Black–Scholes value statistically.

## Benchmark methodology

`Week4BenchmarkRunner` runs JMH with two forks, two 300 ms warmups and three 300 ms measurements per fork. The matrix covers 10,000, 100,000 and 1,000,000 prices or ticks, and 100,000 and 1,000,000 Monte Carlo paths. Worker counts include 1, 2, 4, 8 and the available processor count when supported. The pricing inputs and financial terms are identical across configurations. Market ticks are generated from fixed batch seeds. Results use average milliseconds per complete operation, units per second and ratios of measured times.

The GC profiler supplies heap allocation and GC measurements. The custom profiler samples process CPU time, heap usage and committed virtual memory, plus worker queue counters. Heap usage is sampled at iteration end and virtual memory is not resident memory. Off-heap workspace excludes JVM overhead. Sequential comparisons use scalar sequential as the reference, and market comparisons use scalar one-worker processing. The second speedup column uses the same mode's sequential or one-worker result. JMH score error is the reported confidence interval half-width. Short runs can be noisy.

Run the complete matrix and JFR recordings from PowerShell using `& .\scripts\run-week4.ps1` after building the native library. Use `-Quick` for a smoke matrix and `-SkipBenchmarks` or `-SkipProfile` to run only one of the two. Reports are written under `reports`, and JFR recordings under `target/week4-profiles`. The 10-million-item workload is not included in the default matrix because of memory and run-time cost.

## Verification

Tests cover queue saturation, delayed submission, failure isolation, draining, independent worker arenas, repeated batches, partial vector lanes, ordered results, deterministic Monte Carlo and confidence intervals. The large-allocation test exercises 64 MiB when memory permits. A 2 GiB case is opt-in using `-Dengine.test.2gib=true` and is skipped by default.

## Measured results

The full matrix produced 90 configurations on Windows 11 amd64, an Intel Core i5-12500H, 16 logical processors and approximately 16.8 GB of physical memory. The JVM was Temurin 25.0.5.1 with four preferred double-vector lanes. The reports contain the individual measurements, errors, allocation rates, GC, CPU and queue metrics.

| Financial prices and Greeks | Scalar sequential | Vector sequential | Scalar parallel, 4 workers | Vector parallel, 4 workers | Vector parallel, 16 workers |
|---:|---:|---:|---:|---:|---:|
| 10,000 | 1.87 ms | 0.42 ms | 1.68 ms | 1.27 ms | 1.16 ms |
| 100,000 | 20.11 ms | 5.46 ms | 6.02 ms | 10.22 ms | 7.80 ms |
| 1,000,000 | 186.00 ms | 55.17 ms | 53.63 ms | 32.94 ms | 24.21 ms |

At one million prices, vector parallel with 16 workers measured 7.68× the scalar sequential throughput and 2.28× the vector sequential throughput. At 10,000 prices, vector sequential was about 3× faster than vector parallel with four workers. At 100,000 prices, vector sequential also led the parallel vector configurations shown. The one-million vector parallel 16-worker JMH score was 24.21 ± 4.62 ms, using the reported 99.9% confidence interval half-width.

| Monte Carlo paths | Scalar sequential | Vector sequential | Scalar parallel, 4 workers | Vector parallel, 4 workers | Vector parallel, 16 workers |
|---:|---:|---:|---:|---:|---:|
| 100,000 | 1.91 ms | 0.81 ms | 1.24 ms | 0.56 ms | 0.55 ms |
| 1,000,000 | 19.89 ms | 9.89 ms | 10.13 ms | 3.40 ms | 2.03 ms |

The one-million-path vector parallel result measured 9.79× scalar sequential and 4.87× vector sequential. Parallel simulation partitions use different random streams from the sequential simulation. The validation run used 200,003 paths and produced a parallel estimate of 10.43889 with standard error 0.03304 and interval 10.37413–10.50366. The analytic call price was 10.45058. The maximum absolute pricing and Greeks difference in the benchmark preflight was zero for the sampled inputs, and scalar/vector parallel Monte Carlo prices agreed in that run.

For one million generated ticks, scalar one-worker processing took 412.85 ms, vector one-worker processing took 181.21 ms, and vector processing with 16 workers took 24.83 ms. The corresponding speedups were 16.63× against scalar one-worker and 7.30× against vector one-worker. These timings include generation, ingestion and pricing. They use a different baseline from the pricing-only table.

## Profiling observations

Seven separate three-second JFR recordings are summarized in [week4-jfr-summary.json](../reports/week4-jfr-summary.json). The recordings are under `target/week4-profiles`. JFR samples placed financial work in `VectorBlackScholesEngine.calculate` and vector blend operations. Monte Carlo samples included simulation methods and `RandomSupport.computeNextGaussian`. Market processing also sampled tick generation and buffer access. These are statistical observations from short profiling runs.

The parallel vector pricing recording observed 56 GC pause events totaling 64.2 ms. The sequential vector pricing recording observed 34 totaling 42.8 ms. Both recorded zero monitor-enter events of at least 1 ms. Park durations include idle workers and can accumulate across threads. Queue waiting is measured separately in the JMH CSV. Allocation sample weights are estimates and depend on sampling and JVM compilation. Process CPU utilization is normalized across logical processors. Heap samples and known workspace bytes cover different memory categories. Resident memory and hardware SIMD counters were not collected.

The [native-call microbenchmark](../reports/week4-native-call-benchmark.csv) measured the Java discount calculation at 13.44 ns and the Panama wrapper at 21.14 ns per call. This difference includes wrapper validation and native math. For 4,096 payoffs, the Java off-heap loop measured 43.91 µs and the native wrapper measured 65.18 µs. The native implementation did not improve this isolated workload on this machine. The benchmark excludes random-number generation and includes buffer checks.

## Test results and limitations

The final Maven run completed 37 tests with zero failures and zero errors. One opt-in 2 GiB allocation test was skipped. The existing vector reproducibility assertion was updated to allow 10⁻¹² rounding differences across JVM compilation tiers.

The full matrix uses short iterations and shows substantial uncertainty for some configurations. Results depend on CPU scheduling, thermal behavior, JVM compilation and workload size. The 10-million-item case and 2 GiB allocation were not run. JFR sampling cannot establish SIMD instruction utilization. Parallel processing is synchronous at the public batch boundary, and a nonterminating task can delay graceful shutdown.

## Recommended Week 5 work

1. Measure longer runs and hardware counters to investigate vector allocation and instruction utilization.
2. Tune batch size and add a measured sequential crossover policy for small pricing workloads.
3. Investigate allocation in vector pricing and native wrapper costs before changing kernels.
4. Add sustained-load tests for queue latency, cancellation and shutdown behavior.
