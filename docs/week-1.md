# Week 1 audit and implementation

## Repository audit

The existing Maven project uses `com.panamatrix`, Spring Boot 3.3.5 and JUnit 5. It contains scalar Black–Scholes prices and Greeks, a Spring controller, a separate JDK HTTP server, a static dashboard and tests. Both HTTP implementations remain in place. The README described JDK 25 while the POM targeted 21.

The installed Temurin 25.0.5.1 provides `jdk.incubator.vector` and finalized FFM. The POM targets Java 22, the first release with final FFM. Use JDK 22 or newer. Vector compilation in Week 2 will require `--add-modules jdk.incubator.vector` at compile and runtime. Native calls require `--enable-native-access=ALL-UNNAMED` on the classpath. JDK 25 uses generational ZGC with `-XX:+UseZGC`.

## Backend architecture and priorities

Keep the existing package and entry points. Pricing owns analytic formulas, simulation owns seeded terminal-price sampling, memory owns confined arenas, and config owns allocation defaults.

- [x] Audit existing source and build configuration.
- [x] Add configurable, bounds-checked off-heap float storage with explicit closure.
- [x] Add scalar Monte Carlo with reproducible seeds and online standard error.
- [x] Add mathematical and memory lifecycle tests.
- [x] Add an opt-in JMH benchmark profile.
- [ ] Complete build and benchmark execution with a writable Maven cache.
- [ ] Week 2: vector kernels, native C library and bindings, comparative benchmarks.
- [ ] Week 3: tick ingestion, zero-time and zero-volatility pricing limits, Greek validation.
- [ ] Week 4: GC reporting, CLI and JSON/CSV reports, asynchronous API jobs.
- [ ] After backend validation: React dashboard connected to actual API data.

## Build and run in PowerShell

```powershell
java -version
javac -version
mvn -version
mvn test
mvn package
java -cp target/classes com.panamatrix.App
java -cp target/classes com.panamatrix.WeekOneDemo
```

If the default Maven cache is not writable, use `mvn "-Dmaven.repo.local=$PWD/.maven-cache" test` and ensure dependencies are available.

The JMH profile adds benchmark sources only when enabled. It uses two forks, three warmup iterations and five measurement iterations per case. Generate a classpath and run it with

```powershell
mvn -Pbenchmarks compile dependency:build-classpath "-Dmdep.outputFile=target/benchmark-classpath.txt"
$cp = "target/classes;" + (Get-Content target/benchmark-classpath.txt -Raw).Trim()
java -cp $cp org.openjdk.jmh.Main ScalarBenchmark -rf json -rff target/scalar-benchmark.json
```

No speedup is claimed. The Monte Carlo benchmark includes random generation and payoff computation. Each invocation starts with the same seed.

## Local verification

On Windows amd64 with Temurin 25.0.5.1, the source and test compilation succeeded with `--release 22`. The Week 1 demo allocated 1 MiB, reported the arena closed, and estimated a call price of 10.502920 with standard error 0.046843 over 100,000 paths using seed 42. This is a numerical smoke test, not a performance measurement.

The default Maven cache was unwritable in the development environment. A workspace-local copy allowed compilation. Offline test execution also requires the Surefire and JUnit platform providers. The opt-in JMH dependencies were absent from the original cache, so no benchmark timing is recorded yet.

## Memory ownership

`FloatBuffer.allocate(elements)` owns a confined arena. Use try-with-resources on the creating thread. Bounds are checked before access and the FFM scope rejects access after closure. `EngineConfig.fromSystemProperties()` reads `engine.offHeapBytes` and `engine.seed`. The development default is 1 MiB. For a 2 GiB allocation, pass 536870912 elements to `FloatBuffer.allocate` after checking available memory. Allocation failure is reported as an exception. Closing the arena releases its allocation; process resident memory may not fall immediately.

## Numerical conventions

The simulator samples the exact terminal geometric Brownian motion distribution and discounts European call or put payoffs. It uses Welford's online sample variance and reports the standard error of the mean. The reference test uses a fixed seed, 200,000 paths and a five-standard-error tolerance. Existing analytic pricing currently requires positive maturity and volatility. The limiting cases remain on the Week 3 checklist.
