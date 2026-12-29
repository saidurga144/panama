param(
    [switch]$Quick,
    [switch]$SkipBenchmarks,
    [switch]$SkipProfile,
    [ValidateRange(1, 60)][int]$ProfileSeconds = 3
)

$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & mvn -q -Pbenchmarks test dependency:build-classpath '-Dmdep.outputFile=target/benchmark-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven build or tests failed.' }
    $classpath = 'target/classes;' + (Get-Content target/benchmark-classpath.txt -Raw).Trim()
    if (-not $SkipBenchmarks) {
        $arguments = @('--add-modules', 'jdk.incubator.vector', '--enable-native-access=ALL-UNNAMED',
            '-cp', $classpath, 'com.panamatrix.benchmark.Week4BenchmarkRunner')
        if ($Quick) { $arguments += '--quick' }
        & java @arguments
        if ($LASTEXITCODE -ne 0) { throw 'Week 4 benchmark failed.' }
        $iterations = if ($Quick) { @('-f', '1', '-wi', '1', '-i', '2', '-w', '100ms', '-r', '100ms') }
            else { @('-f', '2', '-wi', '2', '-i', '3', '-w', '300ms', '-r', '300ms') }
        & java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $classpath org.openjdk.jmh.Main 'com[.]panamatrix[.]benchmark[.]Week4NativeCallBenchmark[.]' @iterations '-jvmArgsAppend' '--enable-native-access=ALL-UNNAMED -Xms256m -Xmx512m' '-rf' 'csv' '-rff' 'reports/week4-native-call-benchmark.csv'
        if ($LASTEXITCODE -ne 0) { throw 'Native call benchmark failed. Build the native library first.' }
    }
    if (-not $SkipProfile) {
        & java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $classpath com.panamatrix.profiling.Week4ProfileRunner $ProfileSeconds
        if ($LASTEXITCODE -ne 0) { throw 'Week 4 profiling failed. Build the native library first.' }
    }
} finally {
    Pop-Location
}
