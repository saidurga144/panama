# Week 3 — Market data, Black–Scholes and SIMD

## Repository audit

The existing Java 25 Maven application already contained the Week 1 off-heap buffer and scalar Monte Carlo, Week 2 native and vector Monte Carlo, and a Week 3 market pipeline. Weeks 4 and 5 remain in place. The acceptance work extends the existing pipeline with float SIMD, vector Gamma, configurable instrument universes, expired-time handling, a runnable batch demo, and a larger benchmark matrix.

## Components

| Component | Purpose |
|---|---|
| `MockMarketDataGenerator` | Seeded ticks for AAPL, MSFT, GOOG, TSLA and NVDA. Additional instruments use `SIM-id` symbols. |
| `OffHeapMarketBuffer`, `MarketDataBuffer`, `MarketDataReader` | Confined arena storage, 48-byte records, capacity checks and primitive reading. |
| `BlackScholesEngine`, `NormalDistribution` | European CALL and PUT pricing and the normal density and CDF. |
| `GreeksEngine` | Delta, Gamma, Vega, Theta and existing Rho calculations. |
| `VectorBlackScholesEngine` | Preferred double-vector lanes with scalar tails. |
| `FloatVectorBlackScholesEngine` | Optional float-vector pricing and Greeks with reusable scratch storage. |
| `MarketFinancialPipeline`, `Week3MarketDemo` | Read ticks into reusable results, calculate prices and Greeks, and run the complete seeded workflow. |
| `Week3AcceptanceBenchmark`, `Week3AcceptanceRunner` | JMH average-time and sampled-latency runs with CSV and JSON exports. |

## Model and memory conventions

Options are European and have no dividends. Rates are continuously compounded, time is in years, Vega is per 1.00 absolute volatility change, and Theta is per year. The normal CDF uses the existing symmetric polynomial approximation with an absolute error of about 7.5 × 10⁻⁸. Put–call parity and finite-difference Greeks are tested.

At zero or negative time, prices are intrinsic values. At zero volatility, prices use the discounted deterministic payoff. Undefined derivatives at a payoff kink and Theta at expiry are represented by NaN. The raw-input pricing API supports these cases. The older `OptionInputs` record retains its positive-time and positive-volatility validation.

The float kernel selects 256-bit lanes when the preferred species is at least that wide, and otherwise uses the preferred species. It falls back to double processing for short batches, extreme terms or spots outside its supported range. Full lanes use float arithmetic and scalar tails use double precision. The measured error limits apply to the benchmark's standard terms and spot range. Applications requiring tighter precision should use the double path.

Each market buffer must be used and closed on its creating thread. Clearing resets its logical size and reuses the allocation. The generator's instrument universe and the batch size are independently configurable. A generated tick count is distinct from the number of unique instruments.

## Run the application

With JDK 25 and Maven configured, run from the repository root in PowerShell

```powershell
& .\native\build.ps1
& .\scripts\run-week3.ps1
```

Use `-SkipBenchmarks` to run tests and the demo. Use `-Quick` for shorter JMH runs. Quick runs replace the acceptance benchmark reports.

For a custom run after compilation

```powershell
mvn -q -Pbenchmarks compile dependency:build-classpath "-Dmdep.outputFile=target/week3-acceptance-classpath.txt"
$cp = "target/classes;" + (Get-Content target/week3-acceptance-classpath.txt -Raw).Trim()
java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $cp com.panamatrix.marketdata.Week3MarketDemo --ticks 100000 --batch-size 4096 --instruments 12 --seed 42 --mode float --verify
```

Modes are `scalar`, `vector` and `float`. The optional `--output path` writes JSON. Verification compares every result against scalar pricing and includes that extra work in the reported end-to-end time. Batch latency covers the pipeline stage.

## Benchmark methodology

The full JMH matrix covers 1,000, 10,000 and 100,000 instruments or ticks. Average-time runs use two forks, two 300 ms warmups and three 300 ms measurements. A separate one-fork sampled run records batch P95 and P99 for ingestion and pipelines. The GC profiler reports Java heap allocation and GC activity. The telemetry profiler samples heap usage, committed virtual memory and process CPU time.

Ingestion compares copies of identical pre-generated ticks. Pricing uses identical spot arrays and option terms. Pipeline benchmarks read pre-ingested ticks. End-to-end benchmarks include seeded generation, ingestion, reading, pricing and Greeks. Buffer capacity and explicit float scratch are recorded separately from heap use. Heap utilization uses the configured 512 MiB maximum. Off-heap utilization describes logical batch occupancy. Process RSS and hardware SIMD counters were not collected.

The [average-time CSV](../reports/week3-acceptance-benchmark.csv), [latency CSV](../reports/week3-latency-benchmark.csv) and [JSON summary](../reports/week3-acceptance-summary.json) contain the actual measurements. The [demo summary](../reports/week3-demo-summary.json) records the verified 100,000-tick run.

## Measured results

The full run used Temurin 25.0.5.1 on Windows 11 amd64 with 16 logical processors. It produced 42 average-time configurations and 24 sampled-latency configurations. The preferred double species had four lanes and the float species had eight lanes at 256 bits.

| 100,000-item workload | Scalar or object | Double vector or off-heap | Float vector |
|---|---:|---:|---:|
| Ingestion | 1.246 ms | 0.868 ms | — |
| CALL and PUT prices | 7.679 ms | 2.311 ms | 2.954 ms |
| Greeks | 14.884 ms | 2.782 ms | 3.450 ms |
| Pre-ingested pipeline | 15.635 ms | 4.133 ms | 4.649 ms |
| Generated end-to-end pipeline | 17.754 ms | 6.722 ms | 7.272 ms |

At 100,000 ticks, off-heap ingestion measured approximately 115.2 million ticks/s versus 80.2 million ticks/s for object ingestion. The off-heap buffer occupied 4.8 MB. Object ingestion allocated about 5.34 MiB of Java heap per operation. The double-vector end-to-end run measured 2.64× the scalar throughput. The float-vector path measured 2.44×. Double SIMD led the float path in these workloads.

The separate sampled end-to-end run at 100,000 ticks measured P95/P99 of 20.49/20.94 ms for scalar, 10.24/12.93 ms for double vector, and 9.58/10.99 ms for float vector. These percentiles come from a different JMH run than the average-time scores.

The numerical preflight compared 100,000 deterministic spots from 80 to 121 with strike 100, maturity one year, rate 5% and volatility 20%. Maximum absolute double-vector price error was 1.42 × 10⁻¹⁴. Maximum float-vector price error was 3.12 × 10⁻⁵, Delta error 6.28 × 10⁻⁷, Gamma error 1.94 × 10⁻⁸, Vega error 4.69 × 10⁻⁵ and Theta error 4.37 × 10⁻⁶. The runner checks these against configured tolerances.

The end-to-end demo processed 100,000 ticks across a 12-instrument universe in 25 reusable batches. Its maximum absolute difference across prices and Greeks was 4.52 × 10⁻⁵. Its elapsed time includes scalar verification, so use JMH for throughput comparisons.

## Verification and limitations

The full Maven suite completed 56 tests with zero failures and errors. One opt-in 2 GiB allocation test was skipped. The tests cover 100,000 ticks, scalar and vector agreement, finite-difference Greeks, expiration, zero volatility, extreme finite inputs, buffer lifecycle and earlier weeks' functionality.

Float precision depends on the input scale. The float kernel falls back to double for unsupported terms and extreme spots. The stated tolerances describe the measured standard dataset. Hardware instruction utilization was not measured. JMH results depend on JVM compilation, scheduling and memory pressure. The short sampled run provides an indication of tail latency.

## Change inventory

- Updated the market generator, pipeline, reusable result buffers, scalar expiry handling, and double-vector Gamma output.
- Added `FloatVectorBlackScholesEngine` and `Week3MarketDemo`.
- Added float, expiry, finite-difference, configurable-universe and 100,000-tick tests.
- Added `Week3AcceptanceBenchmark`, `Week3AcceptanceRunner`, the PowerShell workflow and measured reports.
- Updated the README and this report. Earlier Week 3 reports remain available for historical comparison.

Suggested commit groups are the pricing and ingestion changes, acceptance tests, benchmark infrastructure and measurements, and documentation.
