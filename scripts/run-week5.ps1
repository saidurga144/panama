param([switch]$Quick, [switch]$SkipBenchmarks)

$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & mvn -q -Pbenchmarks test dependency:build-classpath '-Dmdep.outputFile=target/week5-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven build or tests failed.' }
    $classpath = 'target/classes;' + (Get-Content target/week5-classpath.txt -Raw).Trim()
    $javaFlags = @('--add-modules', 'jdk.incubator.vector', '--enable-native-access=ALL-UNNAMED', '-cp', $classpath)
    & java @javaFlags com.panamatrix.risk.Week5RiskDemo
    if ($LASTEXITCODE -ne 0) { throw 'Portfolio report generation failed.' }
    if (-not $SkipBenchmarks) {
        $benchmarkArgs = @('com.panamatrix.benchmark.Week5BenchmarkRunner')
        if ($Quick) { $benchmarkArgs += '--quick' }
        & java @javaFlags @benchmarkArgs
        if ($LASTEXITCODE -ne 0) { throw 'JMH benchmark failed.' }
        & java @javaFlags com.panamatrix.risk.Week5WorkflowTiming
        if ($LASTEXITCODE -ne 0) { throw 'Workflow timing failed.' }
    }
} finally {
    Pop-Location
}
