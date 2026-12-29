# Final performance report

The checked-in reports were generated on Windows 11 amd64, Temurin 25.0.5.1, with 16 available processors. The market run used a 1,024-slot ring, 256-tick maximum batches, one warmup and two measured iterations per case. Times below are means of the measured iterations. Throughput is event count divided by mean elapsed time.

## Market pipeline

| Mode | Events | Mean ms | Events/s |
|---|---:|---:|---:|
| Direct vector | 10,000 | 13.85 | 721,816 |
| Disruptor events | 10,000 | 5.70 | 1,754,401 |
| Disruptor off-heap | 10,000 | 7.11 | 1,406,895 |
| Disruptor vector | 10,000 | 14.40 | 694,567 |
| Direct vector | 100,000 | 50.20 | 1,991,998 |
| Disruptor events | 100,000 | 30.48 | 3,280,904 |
| Disruptor off-heap | 100,000 | 27.77 | 3,601,436 |
| Disruptor vector | 100,000 | 30.06 | 3,326,663 |
| Direct vector | 1,000,000 | 143.12 | 6,987,068 |
| Disruptor events | 1,000,000 | 250.00 | 3,999,924 |
| Disruptor off-heap | 1,000,000 | 272.46 | 3,670,315 |
| Disruptor vector | 1,000,000 | 452.42 | 2,210,331 |

At one million events the Disruptor vector run took about 3.16 times the direct vector time. The event-only and off-heap modes perform less work than the pricing modes. The direct and Disruptor vector modes produced matching call-price checksums and all runs reported zero errors.

[Raw market CSV](../reports/final-market-benchmark.csv) and [JSON](../reports/final-market-benchmark.json) include per-iteration mean and tail latency, CPU ratio, allocation rate, heap samples, GC counts, off-heap capacity and peak ring use. Ring percentiles are logarithmic upper bounds. Direct percentiles are exact batch-completion samples. The diagnostic includes setup, data generation and latency collection. Direct measurement also includes sorting its samples. Short runs and Windows process CPU timer granularity can produce noisy values.

The 257-point double-vector comparison measured maximum absolute price error of 1.42e-14 and maximum absolute Greek error of 1.78e-15 against the scalar engine. These samples cover the standard positive-volatility case. Boundary and degenerate cases are covered by the test suite.

## Monte Carlo comparison

The [kernel report](../reports/final-kernel-benchmark.csv) compares identical seeded CALL simulations with two warmups and three measurements. Native library loading is outside the timed section. Random generation and payoff reduction are included.

| Paths | Scalar ms | Vector ms | Native ms | Vector speedup | Native speedup |
|---:|---:|---:|---:|---:|---:|
| 100,000 | 1.59 | 15.36 | 7.04 | 0.10x | 0.23x |
| 1,000,000 | 14.70 | 7.22 | 32.90 | 2.04x | 0.45x |

The maximum observed price difference versus scalar was 3.20e-14. Algorithm scratch capacity is 32 KiB for vector and 64 KiB for native. The report also records heap samples. The short 100,000-path vector measurements show substantial startup or scheduling noise. Use the existing JMH benchmark profile for more rigorous comparisons.

## Collector comparison

[GC comparison](../reports/final-gc-comparison.json) records ten 100,000-event iterations per process with a 256 MiB initial and 512 MiB maximum heap.

| Collector | Mean iteration ms | Events/s | Logged pauses | Max pause ms | P95 pause ms |
|---|---:|---:|---:|---:|---:|
| Default G1 | 53.14 | 1,881,857 | 3 | 2.751 | 2.751 |
| Generational ZGC | 52.26 | 1,913,365 | 15 | 0.022 | 0.022 |

Pause entries include JVM startup and shutdown. G1 collection pauses and ZGC phase pauses have different granularity. These observations do not establish a pause guarantee or a stable throughput advantage. Raw logs are generated under `target/gc-validation`.

## Reproduction

Build the native library and run `& .\scripts\run-final.ps1` from PowerShell with JDK 25 and Maven. The script runs tests and writes the final reports. `-Quick` omits the million-event market cases and replaces the report files with the shorter run. Adjust `-GcEvents` and `-GcIterations` to change the GC workload.
