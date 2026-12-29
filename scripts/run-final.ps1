param(
    [switch]$Quick,
    [ValidateRange(1, 100)][int]$GcIterations = 10,
    [ValidateRange(1000, 10000000)][int]$GcEvents = 100000
)
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & mvn -q test dependency:build-classpath '-Dmdep.outputFile=target/final-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven tests or classpath generation failed.' }
    $classpath = 'target/classes;' + (Get-Content target/final-classpath.txt -Raw).Trim()
    $common = @('--add-modules=jdk.incubator.vector', '--enable-native-access=ALL-UNNAMED', '-Xms256m', '-Xmx512m')
    $benchArgs = @('--add-modules=jdk.incubator.vector', '--enable-native-access=ALL-UNNAMED', '-Xms256m', '-Xmx512m',
        '-cp', $classpath, 'com.panamatrix.benchmark.FinalMarketBenchmark')
    if ($Quick) { $benchArgs += '--quick' }
    & java @benchArgs
    if ($LASTEXITCODE -ne 0) { throw 'Market benchmark failed.' }
    & java @common -cp $classpath com.panamatrix.benchmark.FinalKernelBenchmark
    if ($LASTEXITCODE -ne 0) { throw 'Native kernel benchmark failed. Build the native library first.' }
    New-Item -ItemType Directory -Force target/gc-validation | Out-Null
    foreach ($collector in @('default', 'zgc')) {
        $log = "target/gc-validation/$collector.log"
        $output = "target/gc-validation/$collector.json"
        $flags = @($common)
        if ($collector -eq 'zgc') { $flags += '-XX:+UseZGC' }
        $flags += "-Xlog:gc*:file=${log}:time,uptime,level,tags"
        & java @flags -cp $classpath com.panamatrix.benchmark.GcValidationWorkload $GcEvents $GcIterations $output
        if ($LASTEXITCODE -ne 0) { throw "$collector GC validation failed." }
    }
    & (Join-Path $PSScriptRoot 'summarize-gc.ps1')
    Write-Host 'Wrote reports/final-gc-comparison.json. Raw GC logs are in target/gc-validation.'
} finally { Pop-Location }
