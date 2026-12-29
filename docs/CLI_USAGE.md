# CLI usage

Use JDK 25 and Maven from the repository root. The launcher compiles the project and supplies the Vector API and native-access flags.

```powershell
& .\scripts\run-cli.ps1 help
& .\scripts\run-cli.ps1 price --symbol AAPL --type CALL --spot 180 --strike 175 --rate 0.05 --volatility 0.25 --expiry 1.0 --format json
& .\scripts\run-cli.ps1 greeks --symbol AAPL --type PUT --format csv
& .\scripts\run-cli.ps1 monte-carlo --mode vector --paths 100000 --seed 42
& .\scripts\run-cli.ps1 ingest --ticks 1000000 --mode disruptor --ring-size 1024 --batch-size 256
& .\scripts\run-cli.ps1 ingest --ticks 100000 --mode offheap
& .\scripts\run-cli.ps1 benchmark --instruments 100000 --mode vector --warmup 2 --iterations 3
& .\scripts\run-cli.ps1 benchmark --instruments 100000 --mode native
& .\scripts\run-cli.ps1 benchmark --instruments 100000 --mode disruptor
& .\scripts\run-cli.ps1 benchmark --instruments 100000 --mode e2e
& .\scripts\run-cli.ps1 system-info --format json
```

Alternatively, run `mvn package` and use `java --add-modules=jdk.incubator.vector --enable-native-access=ALL-UNNAMED -jar target/panama-matrix-0.1.0-SNAPSHOT.jar` followed by the command. Build the native library with `& .\native\build.ps1` before using native mode. The default library path is relative to the repository root. Override it with the `engine.native.library` JVM property.

## Commands

* `price` and `greeks` use European options without dividends. Rates and volatility are decimals, expiry is in years, Vega is per unit of volatility and Theta is per year. Symbols select a default spot from AAPL, MSFT, GOOG, TSLA and NVDA. Explicit inputs override defaults.
* `monte-carlo` supports scalar, vector and native modes with a reproducible seed.
* `ingest` generates mock ticks. The Disruptor mode prices and calculates Greeks. Off-heap mode writes and reads reusable batches. Their checksums represent call prices and spot prices respectively.
* `benchmark` accepts scalar and vector for batch option pricing, mc-scalar, mc-vector and native for Monte Carlo paths, disruptor for off-heap ring ingestion, and e2e for ring ingestion plus vector pricing. In Monte Carlo modes `--instruments` specifies paths. The CLI timer includes setup and teardown, including native loading. Use the final reports or JMH for more controlled comparisons.
* `system-info` reports JVM and collector names, heap usage and tracked live market-buffer bytes. The throughput counter covers Disruptor events in the current process, so a newly launched process reports zero. Other native allocations are outside the market-buffer counter.

All commands support `--format text|csv|json`. Invalid arguments print an error to standard error and return a nonzero exit code. The existing `--server` entry point remains available.
