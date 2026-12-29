# JVM configuration

Java 25 runs ZGC in generational mode with `-XX:+UseZGC`. On the tested Temurin 25.0.5.1 runtime, `-XX:+ZGenerational` produced a warning that support for the option was removed in Java 24. Do not include that flag. ZGC initialization logs showed both young and old generation workers.

For a packaged CLI run in PowerShell

```powershell
mvn -q package
New-Item -ItemType Directory -Force logs | Out-Null
java -XX:+UseZGC -Xms256m -Xmx512m '-Xlog:gc*:file=logs/gc.log:time,uptime,level,tags' `
  --add-modules=jdk.incubator.vector --enable-native-access=ALL-UNNAMED `
  -jar target/panama-matrix-0.1.0-SNAPSHOT.jar ingest --ticks 100000 --mode disruptor
```

Choose heap limits for the deployment. The validation uses 256 MiB initial and 512 MiB maximum heap. The detailed logs include collector activity and pause phases. ZGC manages the Java heap. The application owns and closes its `Arena` allocations independently.

`scripts/run-final.ps1` runs identical workloads in separate default-collector and ZGC processes. It stores raw logs under `target/gc-validation` and summarizes pause entries, heap samples, latency and throughput in [the GC comparison](../reports/final-gc-comparison.json). Pause counts include startup and shutdown log entries. ZGC phase pauses and G1 collection pauses have different granularity. MXBean collection times are not used as a substitute for logged pause durations.
