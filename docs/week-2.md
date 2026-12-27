# Week 2 execution checklist

## Audit and decisions

The repository uses Maven, `com.panamatrix`, Java 22 bytecode and an opt-in JMH profile. Week 1's `ScalarMonteCarlo` samples terminal geometric Brownian motion with `SplittableRandom.nextGaussian()`, discounts the payoff and uses Welford's online variance. The analytic Black–Scholes pricer and confined off-heap float buffer remain unchanged.

The installed tools are Temurin 25.0.5.1 and Maven 3.10.3 on Windows amd64. The build now targets Java 25 and enables the incubating `jdk.incubator.vector` module at compilation and in tests. Run applications using the same module flag. This keeps the compiler and runtime Vector API versions aligned.

## Phase 1 — Vector API

- [x] Audit scalar inputs, random stream, payoff and variance.
- [x] Configure Maven compiler and test JVM module flags.
- [x] Add `VectorMonteCarlo` using preferred double lanes and batches of up to 4,096 paths.
- [x] Retain scalar Gaussian generation and seed for directly comparable paths.
- [x] Handle scalar tails and combine centered batch variance.
- [x] Add scalar/vector tests for calls, puts, lane boundaries, batch boundaries, reproducibility and invalid inputs.
- [x] Verify the complete Maven test suite with JDK 25.

## Phase 2 — SIMD benchmarks

- [x] Add JMH scalar/vector workloads with identical parameters and seeds.
- [x] Record warmup, forks, measurement iterations, latency and paths per second.
- [x] Generate CSV and calculate speedup and numerical error from measured results.
- [x] Record JDK, architecture, vector lane count and allocation measurements.
- [ ] Investigate further optimization toward the 4x–8x target.

## Phase 3 — Native C

- [x] After vector tests pass, add a C header and implementation.
- [x] Compile the Windows x64 DLL with Visual Studio Build Tools and verify it loads in Java.

## Phase 4 — Panama

- [x] Bind exported functions using `SymbolLookup`, `Linker`, `FunctionDescriptor` and `MethodHandle`.
- [x] Document ownership, error handling and native-access flags below.
- [x] Test native results against Java and integrate with the existing backend.

## Phase 5 — Comparison

- [x] Add scalar, vector and native benchmarks under equivalent workloads.
- [x] Record the final three-way run in `reports/week2-benchmark.csv`.

## Vector implementation

The vector engine fills a reusable batch with the same Gaussian stream as the scalar engine. Double vectors compute terminal prices and payoffs, then accumulate centered squared deviations. Remaining lanes use scalar arithmetic. Batch statistics are combined with the parallel variance formula. The vector exponential may differ slightly from `Math.exp` in rounding.

## PowerShell

```powershell
java -version
javac -version
mvn -version
mvn test
java --add-modules jdk.incubator.vector -cp target/classes com.panamatrix.WeekOneDemo
```

For code using `VectorMonteCarlo`, also pass `--add-modules jdk.incubator.vector` to the Java launcher. Maven needs access to its dependency cache and Maven Central when artifacts are missing.

## Native library and benchmarks

Build the Windows x64 DLL with the Visual Studio C++ Build Tools installed. The script locates the x64 compiler environment using `vswhere` when `cl.exe` is absent from PATH. The generated files are ignored by Git.

```powershell
& .\native\build.ps1
mvn test
mvn -Pbenchmarks compile dependency:build-classpath "-Dmdep.outputFile=target/benchmark-classpath.txt"
$cp = "target/classes;" + (Get-Content target/benchmark-classpath.txt -Raw).Trim()
java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $cp com.panamatrix.benchmark.BenchmarkRunner
```

Use `--quick` for a short smoke run or `--java-only` to omit the native benchmark. Both modes overwrite the report files. The full run uses two forks, three one-second warmup iterations and five one-second measurement iterations per implementation and path count. The JMH GC profiler reports Java allocation per operation. Scratch bytes describe explicitly allocated batch storage, including native buffers, and do not represent process RSS or peak heap usage.

The native library owns no caller buffers. `NativeMathLibrary` owns a confined arena for the loaded library and must be used and closed on its creating thread. `NativeMonteCarlo` owns a separate confined arena for its input and output buffers for each simulation. The C function returns a status for invalid arguments or non-finite results, which Java translates to exceptions. The library path can be overridden with `-Dengine.native.library=... `. Native calls require `--enable-native-access=ALL-UNNAMED` on the classpath. Tests requiring the DLL are skipped when it has not been built.

The benchmark measures end-to-end simulations, including random generation, allocation and variance calculation. Scalar, vector and native implementations use the same seed and inputs. Vector and native floating-point functions can differ slightly in rounding. Speedup is scalar latency divided by the compared latency.

## Measured results

The full JMH 1.37 run used Temurin 25.0.5.1 on Windows 11 amd64, 16 available logical processors and four double lanes. Each case used two forks, three one-second warmups and five one-second measurements. The CSV contains the full precision values and allocation data.

| Paths | Scalar ms | Vector ms | Native ms | Vector speedup | Native speedup |
|---:|---:|---:|---:|---:|---:|
| 10,000 | 0.344 | 0.148 | 0.667 | 2.32x | 0.52x |
| 100,000 | 3.487 | 1.438 | 7.957 | 2.42x | 0.44x |

The 4x–8x target was not reached. Gaussian generation remains scalar and the native version copies samples through off-heap buffers. Profiling these costs and testing larger workloads are next steps. These results describe this machine and workload.

The largest observed vector price difference across the two reported workloads was approximately 5.2e-14. The native price and standard error matched the scalar result at the reported precision. The complete Maven suite passed 14 tests with the DLL built, including the native tests.
