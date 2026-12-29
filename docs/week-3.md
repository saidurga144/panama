# Week 3 — Market data, pricing and Greeks

The current acceptance workflow, including float SIMD, vector Gamma and 100,000-instrument measurements, is documented in [WEEK3_REPORT.md](WEEK3_REPORT.md). This page retains the earlier Week 3 audit and measurements.

## Audit and execution checklist

The repository uses `com.panamatrix`, Maven, JDK 25 and the incubating Vector API. The existing Week 1 `FloatBuffer` owns a confined arena. Week 2 provides scalar, vector and native Monte Carlo engines, a C library and Panama bindings. The initial audit ran all 14 existing tests with the Windows DLL present. All passed.

- [x] Audit and verify the Week 1 and Week 2 baseline.
- [x] Add deterministic, multi-symbol tick generation, paced streaming and reusable off-heap batches.
- [x] Test generation, reading, validation, capacity, overflow and lifecycle.
- [x] Implement scalar European pricing with expiration and zero-volatility limits.
- [x] Implement Delta, Vega and Theta and validate against finite differences.
- [x] Add vector pricing and Greeks with scalar tails and accuracy tests.
- [x] Connect off-heap ticks to scalar and vector financial results and test end to end.
- [x] Add JMH ingestion, pricing, Greeks and pipeline workloads with CSV and JSON reporting.
- [x] Run the full test suite and collect the measured reports.

## Data and ownership

`MarketTick` is the object representation. `MockMarketDataGenerator` generates seeded synthetic prices for AAPL, MSFT, GOOG, TSLA and NVDA. Its timestamps are epoch milliseconds derived from the supplied start time and tick rate. Unpaced batches are suitable for tests and benchmarks. Continuous ingestion uses a monotonic clock to pace ticks and delivers the reusable buffer synchronously.

`OffHeapMarketBuffer` owns a confined arena with 48 bytes per tick. `MarketDataBuffer` tracks the logical size and rejects overflow. `MarketDataReader` exposes primitive cursor fields. Clear and reuse the buffer after processing. Readers must not be retained across reuse. Use and close the buffer on its creating thread.

`MarketFinancialPipeline` fills a reusable `FinancialResultsBuffer` with symbols, timestamps, volumes, spots, prices and Greeks. It accepts scalar or vector mode and records batch latency and rejected records. Common option terms are validated before processing. Tick validation occurs at ingestion.

## Mathematical conventions

`BlackScholesEngine` prices European options without dividends. Rates are continuously compounded and time is in years. The existing `BlackScholesPricer` delegates to the shared engine. Its `OptionInputs` retains its original positive-time and positive-volatility contract. The new raw-input engine accepts zero time and zero volatility.

At expiry prices equal intrinsic value. At zero volatility prices equal discounted deterministic payoffs. Delta and gamma at a payoff kink are undefined and represented by NaN. Theta is reported per year and is represented by NaN at expiry or at a deterministic kink. Vega is per 1.00 absolute volatility change and its percentage-point accessor divides by 100. At a zero-volatility forward-at-the-money kink, Vega is the right-hand limit. Daily Theta accessors divide annual Theta by 365.

`NormalDistribution` uses the same symmetric polynomial CDF approximation as the original pricer, with absolute error approximately 7.5e-8. The vector engine evaluates this polynomial with double lanes and uses Vector API logarithm, exponential and square-root-derived scalar constants. Remaining lanes and deterministic cases use the scalar engine. Finite-difference tests use a tolerance that includes CDF approximation error.

## PowerShell commands

Use JDK 25 and Maven. The native test runs when the Windows DLL is present.

```powershell
java -version
javac -version
mvn -version
& .\native\build.ps1
mvn test
mvn -Pbenchmarks compile dependency:build-classpath "-Dmdep.outputFile=target/benchmark-classpath.txt"
$cp = "target/classes;" + (Get-Content target/benchmark-classpath.txt -Raw).Trim()
java --add-modules jdk.incubator.vector -cp $cp com.panamatrix.benchmark.Week3BenchmarkRunner
```

Add `--quick` for a smoke run. It overwrites the reports, so run without that flag to restore full measurements.

## Reporting

The full JMH run uses two forks, two 500 ms warmups and three 500 ms measurement iterations per workload. Ingestion compares validated copies of identical pre-generated ticks. The object path allocates one record per tick and the off-heap path reuses its arena. JMH GC profiling reports Java allocation bytes per operation and MB per second. The reported off-heap buffer size excludes JVM and object overhead. These figures do not measure process RSS.

Pricing and Greek CSVs report milliseconds per batch and scalar-to-vector speedup. Scalar Greek calculation includes the pricing intermediates. The JSON summary includes the full measurements, pipeline latency, allocation rates, environment and maximum absolute scalar/vector differences. Results depend on the host and workload.

## Measured run

The full run used Temurin 25.0.5.1 on Windows 11 amd64 with four double lanes. All 24 tests passed, including the native tests.

| Batch | Object ingestion | Off-heap ingestion | Scalar pricing | Vector pricing | Scalar Greeks | Vector Greeks |
|---:|---:|---:|---:|---:|---:|---:|
| 1,024 | 0.0239 ms | 0.0183 ms | 0.164 ms | 0.0803 ms | 0.312 ms | 0.0821 ms |
| 16,384 | 0.372 ms | 0.301 ms | 2.529 ms | 1.266 ms | 4.953 ms | 1.263 ms |

At 16,384 ticks, measured ingestion throughput was approximately 44.1 million ticks/s for objects and 54.5 million ticks/s for the off-heap buffer. The vector pricing workload allocated approximately 1.57 MB of Java heap per batch, so allocation reduction in the vector kernel remains an optimization opportunity. The JSON report contains the measured pipeline latencies and allocation rates.
