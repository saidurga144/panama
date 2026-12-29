# PanamaMatrix

PanamaMatrix is a Java 25 quantitative pricing engine for European options. It includes Black–Scholes prices and Greeks, scalar and SIMD Monte Carlo, native C integration, off-heap market ingestion, and bounded parallel processing.

## Disruptor, ZGC and CLI

The final market pipeline uses an LMAX Disruptor ring and a consumer-owned off-heap workspace. The CLI exposes pricing, Greeks, Monte Carlo, ingestion, benchmarks and JVM information.

```powershell
& .\native\build.ps1
& .\scripts\run-cli.ps1 price --symbol AAPL --type CALL --spot 180 --strike 175 --format json
& .\scripts\run-cli.ps1 ingest --ticks 100000 --mode disruptor
& .\scripts\run-final.ps1
```

The final workflow runs regression tests and generates measured reports. See the [CLI guide](docs/CLI_USAGE.md), [Disruptor design](docs/DISRUPTOR_INTEGRATION.md), [JVM configuration](docs/JVM_CONFIGURATION.md), [performance report](docs/FINAL_PERFORMANCE_REPORT.md) and [project report](docs/FINAL_PROJECT_REPORT.md).

The complete [Week 3 market-data and pricing application](docs/WEEK3_REPORT.md) supports seeded instrument universes, reusable off-heap batches, scalar pricing, and double or float SIMD. Run its acceptance tests, demo and benchmarks from PowerShell

```powershell
& .\native\build.ps1
& .\scripts\run-week3.ps1
```

Use `-Quick` for a smoke benchmark or `-SkipBenchmarks` for tests and the 100,000-tick demo. The full benchmark writes measured CSV and JSON reports under `reports`.

Week 5 adds portfolio valuation, aggregated Greeks, historical and Monte Carlo VaR, expected shortfall, and parallel stress testing. The [Week 5 report](docs/WEEK5_REPORT.md) explains the models, conventions and measured results.

## Week 5 workflow

With JDK 25 and Maven configured, run from the repository root in PowerShell.

```powershell
& .\native\build.ps1
& .\scripts\run-week5.ps1
```

Use `& .\scripts\run-week5.ps1 -SkipBenchmarks` for tests and synthetic risk reports, or add `-Quick` for a shorter benchmark run. The full workflow writes portfolio and stress reports under `reports`.

- [Risk summary](reports/week5-risk-summary.json)
- [VaR results](reports/var-results.csv)
- [Stress results](reports/week5-stress-test-results.csv)
- [Portfolio benchmarks](reports/week5-portfolio-benchmark.csv)
- [End-to-end timings](reports/week5-workflow-timing.csv)

## Getting started

Install JDK 25, Maven 3.9 or later, and the Visual Studio C++ Build Tools for the Windows native library. Run these commands in PowerShell from the repository root.

```powershell
java -version
javac -version
mvn -version
& .\native\build.ps1
mvn test
```

Run the scalar pricing example or the existing HTTP server after compiling.

```powershell
mvn compile
java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp target/classes com.panamatrix.App
java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp target/classes com.panamatrix.App --server
```

The server defaults to port 8080. The health endpoint is `/api/health` and the pricing endpoint is `/api/price`. The example uses spot 100, strike 100, one year to maturity, a 5% risk-free rate and 20% volatility. The model assumes European exercise and no dividends. Theta is per year, and Vega and Rho use a 1.00 absolute change in their respective inputs.

## Week 4 benchmarks and profiling

Build the native library first, then run the full test, JMH and JFR workflow.

```powershell
& .\scripts\run-week4.ps1
```

The full matrix takes several minutes. A smoke run replaces the benchmark reports with shorter measurements.

```powershell
& .\scripts\run-week4.ps1 -Quick
& .\scripts\run-week4.ps1 -SkipBenchmarks
& .\scripts\run-week4.ps1 -SkipProfile
```

JFR recordings are written to `target/week4-profiles`. Results are written to `reports`.

- [Week 4 report](docs/WEEK4_REPORT.md) covers architecture, actual measurements and limitations.
- [Week 4 baseline](reports/week4-baseline.csv) records the existing workloads.
- [Parallel benchmark](reports/week4-parallel-benchmark.csv) and [performance summary](reports/week4-performance-summary.json) contain the full JMH matrix.
- [Native-call benchmark](reports/week4-native-call-benchmark.csv) and [JFR summary](reports/week4-jfr-summary.json) cover native overhead and profiling observations.

## Architecture

| Component | Purpose |
|---|---|
| `pricing` and `greeks` | Scalar and vector Black–Scholes calculations and reusable result arrays |
| `simulation` | Scalar, vector, native and deterministic parallel Monte Carlo |
| `nativebridge` and `native` | Panama bindings and the C mathematical library |
| `memory` and `marketdata` | Confined off-heap buffers, ingestion, bounded workers and ordered results |
| `profiling` and `src/jmh` | JFR recording, JMH benchmarks and report generation |

Workers own their confined arenas and close them on shutdown. Parallel pricing writes disjoint array ranges. Queue capacity and worker counts are configurable through `BatchProcessor`.

## Earlier stages

- [Week 1 audit and commands](docs/week-1.md)
- [Week 2 execution checklist](docs/week-2.md)
- [Week 3 implementation guide](docs/week-3.md)
