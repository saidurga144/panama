$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    $summaries = @()
    foreach ($collector in @('default', 'zgc')) {
        # G1 reports completed pauses under gc, ZGC under gc,phases.
        $pauses = @(
            Get-Content "target/gc-validation/$collector.log" | ForEach-Object {
                if ($_ -match '\[gc(?:,phases)?\s*\].*GC\(\d+\).*Pause .*?([\d.]+)ms') { [double]$Matches[1] }
            } | Sort-Object
        )
        $workload = Get-Content "target/gc-validation/$collector.json" -Raw | ConvertFrom-Json
        $flags = @('--add-modules=jdk.incubator.vector', '--enable-native-access=ALL-UNNAMED', '-Xms256m', '-Xmx512m')
        if ($collector -eq 'zgc') { $flags += '-XX:+UseZGC' }
        $summaries += [ordered]@{
            configuration = $collector; flags = $flags; collectors = $workload.collectors
            pauseCount = $pauses.Count
            maxPauseMs = if ($pauses.Count) { $pauses[-1] } else { $null }
            p95PauseMs = if ($pauses.Count) { $pauses[[Math]::Ceiling($pauses.Count * .95) - 1] } else { $null }
            totalPauseMs = ($pauses | Measure-Object -Sum).Sum
            rows = $workload.rows
        }
    }
    @{ generatedAt = (Get-Date).ToUniversalTime().ToString('o'); configurations = $summaries } |
        ConvertTo-Json -Depth 8 | Set-Content -Encoding utf8 reports/final-gc-comparison.json
} finally { Pop-Location }
