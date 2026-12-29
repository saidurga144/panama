# Week 5 — Portfolio risk analytics

## Architecture

The existing Java 25 engine provides confined off-heap market buffers, scalar and Vector API Black–Scholes pricing, Greeks, Monte Carlo simulation, and bounded workers. Week 5 reuses these components. The existing native integration remains available.

The `portfolio` package contains immutable instruments, option terms, positions and portfolios. `MarketSnapshot.from` copies the latest tick for each mapped symbol while the caller owns the confined buffer. Missing marks fail valuation. Equities use the underlying mark and options use a Black–Scholes theoretical mark. A position's entry price is per unit before the contract multiplier. All prices and values must use a common currency.

`PortfolioManager` values positions sequentially or through the Week 4 bounded dispatcher. Workers write separate result slots and aggregation follows input order with compensated sums. Long quantities have positive signed units and short quantities negative signed units. Unrealized P&L equals signed units multiplied by the difference between the current mark and entry price.

The `risk` package reprices the portfolio under historical returns and simulated returns. Scalar pricing uses the existing Black–Scholes engine. Vector pricing uses the existing Vector API engine across scenario spots for each option. Parallel execution partitions scenarios into bounded batches. A `LossDistribution` retains a sorted copy and supports both confidence levels.

## Conventions and assumptions

- Options are European, without dividends, with continuously compounded rates and annualized implied volatility. Initial option maturity and volatility must be positive.
- Delta is signed underlying units. Equity delta equals signed quantity, and option delta includes the contract multiplier. Summed delta across symbols is a unit total and does not represent a single tradable hedge.
- Vega is currency per 1.00 absolute volatility change. Theta is currency per year of calendar time. Both include signed quantities and multipliers.
- Risk horizons use 252 trading days per year. Option time to maturity decreases by the risk horizon. Horizons beyond an option's expiry are rejected because the model does not simulate an earlier exercise payoff.
- Historical scenarios are simple returns over the supplied horizon. Every held underlying must have a finite return greater than −100% in each scenario.
- Monte Carlo uses correlated lognormal prices with a common annual drift and volatility. Correlation is the common Brownian factor correlation in the range 0 to 1. Each scenario has a seed derived from the configured seed and scenario index. Symbols are sorted before assigning random draws. Changing the set of symbols can change their streams.
- Rates and implied volatilities remain fixed during VaR simulations. Stress tests can shift them. Stress scenarios are instantaneous. Spot and volatility shocks are relative changes, while rate shifts are additive percentage-point changes. A +10% relative volatility shock changes 20% volatility to 22%.
- Loss is baseline value minus scenario value. VaR uses the nearest-rank empirical quantile at 95% or 99%. Expected shortfall averages the worst `(1 − confidence) × observations` mass, including a fractional boundary observation when needed. Ties follow the same weighting rule. Gains can produce negative VaR and expected shortfall. VaR is not a guaranteed maximum loss.

## Example results

The checked-in reports use a synthetic portfolio with two equities and two options. The historical source consists of 252 synthetic one-day returns with seed 12345. The Monte Carlo model uses 20,000 one-day scenarios, seed 42, annual drift 3%, volatility 25% and correlation 0.55. Values are in the example's common currency units.

| Measure | Result |
|---|---:|
| Market value | 6,656.50 |
| Unrealized P&L | 796.50 |
| Delta | −215.17 |
| Vega | −4,931.76 |
| Theta | 2,002.39 |
| Historical VaR / ES at 95% | 375.50 / 432.27 |
| Historical VaR / ES at 99% | 462.01 / 545.36 |
| Monte Carlo VaR / ES at 95% | 323.46 / 413.68 |
| Monte Carlo VaR / ES at 99% | 467.68 / 551.09 |

The combined stress applies a 20% spot decrease, 20% relative volatility increase and a one-percentage-point rate increase. It produces P&L of +1,412.83 for this particular portfolio. The +5% spot scenario produces −744.90. These are model outputs for the synthetic positions.

The [risk report](../reports/week5-risk-summary.json) includes the timestamp, configuration, assumptions and all eight shocks. [VaR results](../reports/var-results.csv) and [stress results](../reports/week5-stress-test-results.csv) provide tabular exports. The canonical `portfolio-summary.json`, `portfolio-risk-report.json` and `stress-test-results.csv` are also generated.

## Performance measurements

The [JMH CSV](../reports/week5-portfolio-benchmark.csv) contains 38 configurations. Runs used Java 25.0.5.1 on Windows 11 amd64 with 16 logical processors, four workers, two forks, two 300 ms warmups and three 300 ms measurements per fork. The [metadata](../reports/week5-benchmark-metadata.json) records the setup. The CSV includes latency, throughput, speedup, heap allocation, sampled heap and virtual memory, CPU utilization and GC. CPU utilization is normalized across logical processors. Virtual memory is committed virtual memory. The JMH error column is the reported 99.9% confidence interval half-width.

| Workload | Baseline | Compared | Speedup |
|---|---:|---:|---:|
| 10,000-position valuation | 1.067 ms sequential | 0.607 ms parallel | 1.76× |
| 100 positions, 256 historical scenarios | 1.131 ms scalar | 0.394 ms vector sequential | 2.87× |
| 100 positions, 1,024 historical scenarios | 4.347 ms scalar | 0.957 ms vector parallel | 4.54× |
| 10,000 positions, 8 stress scenarios | 5.116 ms sequential | 2.649 ms parallel | 1.93× |
| 100 positions, 1,024 Monte Carlo scenarios | 1.512 ms vector sequential | 0.992 ms vector parallel | 1.52× |

At 100 positions and 256 Monte Carlo scenarios, parallel execution took 0.498 ms versus 0.423 ms sequential. A single 256-scenario batch provides little opportunity for parallelism. The 100-position historical vector workload allocated about 1.28 MB per operation at 256 scenarios versus about 0.76 MB for scalar pricing. The short runs have considerable uncertainty in some configurations.

The risk preflight compared scalar and parallel vector Monte Carlo losses and observed a maximum absolute difference of zero for its sample. JUnit also checks known quantiles, fractional tails, option expiry, deterministic seeds, a correlated hedge and a 10,000-position portfolio.

The separate [workflow timings](../reports/week5-workflow-timing.csv) include portfolio construction, ingestion, risk calculation, worker startup and report file writes. Five warmed runs ranged from 38.08 to 51.09 ms, averaging 43.47 ms. Filesystem caching and process CPU timer resolution affect these readings. The JMH operations exclude report I/O. A separate loss-distribution microbenchmark measures sorting and statistics.

## Verification and reproduction

The final Maven run completed 50 tests with zero failures or errors and one skipped opt-in 2 GiB allocation test. The Week 1–4 tests remain in the suite.

From PowerShell with JDK 25 and Maven configured, run

```powershell
& .\native\build.ps1
& .\scripts\run-week5.ps1
```

Use `-Quick` for a smoke benchmark or `-SkipBenchmarks` to generate the example reports and run tests. The quick run replaces benchmark reports with shorter measurements. The script runs Maven with the benchmark profile, generates the synthetic report, runs JMH and measures the complete workflow.

## Limitations and Week 6

The model uses a common volatility and nonnegative correlation for simulated underlying returns. It omits dividends, transaction costs, liquidity, currency conversion and changing implied volatility in VaR. Historical example data is synthetic. Empirical 99% tail estimates from 252 observations use only 2.52 observations of tail mass.

Recommended next steps include validated multi-factor covariance models, real historical data ingestion, convergence and backtesting checks, and measured batch-size crossover policies. Longer benchmark runs and allocation profiling would help guide vector and parallel tuning.
