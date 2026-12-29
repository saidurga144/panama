# Week 4 — Parallel financial processing

## Baseline audit

The existing Java 25 Maven project contains scalar, SIMD and native Monte Carlo engines, Black–Scholes pricing and Greeks, and a reusable off-heap market-data pipeline. The native DLL was present and its tests ran. Maven 3.10.3 and Temurin 25.0.5.1 were used on Windows 11 amd64.

The initial suite passed 24 tests with no failures or skips. Existing JMH financial and Monte Carlo workloads completed. `reports/week4-baseline.csv` records their measurements. The baseline uses one fork, two 500 ms warmups and three 500 ms measurements. It is a short baseline with substantial uncertainty for some cases. GC profiler allocation is Java heap allocation, and known off-heap bytes cover explicit workload buffers only. Process RSS was not measured.

Existing market buffers use confined arenas. They must remain on their creating thread. Parallel work will use primitive snapshots and disjoint output ranges, with worker-owned confined buffers where ingestion needs scratch storage. The existing scalar, vector and native engines will remain available.

## Reproducing the baseline

Build the native DLL with `& .\native\build.ps1`, set JDK 25 as `JAVA_HOME`, then run `& .\scripts\record-week4-baseline.ps1`. The script runs the existing JMH workloads and writes the baseline CSV.
