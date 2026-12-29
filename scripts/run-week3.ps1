param([switch]$Quick, [switch]$SkipBenchmarks)

$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & mvn -q -Pbenchmarks test dependency:build-classpath '-Dmdep.outputFile=target/week3-acceptance-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven build or tests failed.' }
    $classpath = 'target/classes;' + (Get-Content target/week3-acceptance-classpath.txt -Raw).Trim()
    $javaFlags = @('--add-modules', 'jdk.incubator.vector', '--enable-native-access=ALL-UNNAMED', '-cp', $classpath)
    & java @javaFlags com.panamatrix.marketdata.Week3MarketDemo --ticks 100000 --batch-size 4096 --instruments 12 --seed 42 --mode float --verify --output reports/week3-demo-summary.json
    if ($LASTEXITCODE -ne 0) { throw 'Market data demo failed.' }
    if (-not $SkipBenchmarks) {
        $benchmarkArgs = @('com.panamatrix.benchmark.Week3AcceptanceRunner')
        if ($Quick) { $benchmarkArgs += '--quick' }
        & java @javaFlags @benchmarkArgs
        if ($LASTEXITCODE -ne 0) { throw 'JMH acceptance benchmarks failed.' }
    }
} finally {
    Pop-Location
}
