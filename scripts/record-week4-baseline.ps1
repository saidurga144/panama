param([switch]$Reuse)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $dir = 'target/week4-audit'
    New-Item -ItemType Directory -Force $dir, reports | Out-Null
    if (!$Reuse) {
        & mvn -q -Pbenchmarks compile dependency:build-classpath "-Dmdep.outputFile=target/benchmark-classpath.txt"
        if ($LASTEXITCODE -ne 0) { throw 'Maven compilation failed' }
        $cp = 'target/classes;' + (Get-Content target/benchmark-classpath.txt -Raw).Trim()
        $flags = '--add-modules=jdk.incubator.vector --enable-native-access=ALL-UNNAMED'
        & java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $cp org.openjdk.jmh.Main 'com[.]panamatrix[.]benchmark[.](MarketIngestionBenchmark|FinancialBatchBenchmark|MarketPipelineBenchmark)[.]' -wi 2 -i 3 -w 500ms -r 500ms -f 1 -prof gc -jvmArgsAppend $flags -rf csv -rff "$dir/financial.csv" *> "$dir/financial.log"
        if ($LASTEXITCODE -ne 0) { throw 'Financial baseline failed' }
        & java --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $cp org.openjdk.jmh.Main 'com[.]panamatrix[.]benchmark[.](ScalarBenchmark|VectorBenchmark|NativeBenchmark)[.]monteCarlo' -p paths=10000,100000 -wi 2 -i 3 -w 500ms -r 500ms -f 1 -prof gc -jvmArgsAppend $flags -rf csv -rff "$dir/monte-carlo.csv" *> "$dir/monte-carlo.log"
        if ($LASTEXITCODE -ne 0) { throw 'Monte Carlo baseline failed' }
    }
    $rows = @(Import-Csv "$dir/financial.csv") + @(Import-Csv "$dir/monte-carlo.csv")
    $jdk = (& java --version | Select-Object -First 1).Trim()
    $culture = [Globalization.CultureInfo]::InvariantCulture
    $result = foreach ($row in $rows | Where-Object { $_.Benchmark -notlike '*:*' }) {
        $name = $row.Benchmark
        $method = ($name -split '\.')[-1]
        $size = if ($row.'Param: paths') { [long]$row.'Param: paths' } else { [long]$row.'Param: size' }
        $ms = [double]::Parse($row.Score, $culture)
        $related = @{}
        foreach ($metric in $rows | Where-Object { $_.Benchmark -like ($name + ':gc.*') }) {
            $metricSize = if ($metric.'Param: paths') { [long]$metric.'Param: paths' } else { [long]$metric.'Param: size' }
            if ($metricSize -eq $size) { $related[($metric.Benchmark -split ':')[-1]] = $metric.Score }
        }
        $workload = if ($method -eq 'monteCarlo') { 'monte-carlo' } elseif ($method -match 'Ingestion') { 'ingestion' } elseif ($method -match 'Pipeline') { 'pipeline' } elseif ($method -match 'Greeks') { 'greeks' } else { 'pricing' }
        $implementation = if ($method -eq 'monteCarlo') { ($name -split '\.')[-2] -replace 'Benchmark$','' } else { $method -replace 'Prices$|Greeks$|Pipeline$|Ingestion$','' }
        $offHeap = if ($method -eq 'offHeapIngestion' -or $workload -eq 'pipeline') { $size * 48 } elseif ($workload -eq 'monte-carlo' -and $implementation -eq 'Native') { 65536 } else { 0 }
        [pscustomobject]@{
            workload = $workload; implementation = $implementation; units = $size; latency_ms = $ms
            units_per_second = $size * 1000.0 / $ms; score_error_ms = $row.'Score Error (99.9%)'
            heap_alloc_bytes_per_op = $related['gc.alloc.rate.norm']; allocation_mb_per_sec = $related['gc.alloc.rate']
            gc_count = $related['gc.count']; gc_time_ms = $related['gc.time']; known_offheap_bytes = $offHeap
            jdk = $jdk; os = [Environment]::OSVersion.VersionString; arch = $env:PROCESSOR_ARCHITECTURE
            cpu = $env:PROCESSOR_IDENTIFIER; logical_processors = [Environment]::ProcessorCount
            forks = 1; warmup_iterations = 2; measurement_iterations = 3; iteration_ms = 500
        }
    }
    if (@($result).Count -ne 22) { throw "Expected 22 baseline rows, got $(@($result).Count)" }
    $result | Export-Csv reports/week4-baseline.csv -NoTypeInformation -Encoding utf8
} finally { Pop-Location }
