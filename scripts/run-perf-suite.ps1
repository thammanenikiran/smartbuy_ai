param(
    [ValidateSet("baseline", "optimized")]
    [string]$Phase = "baseline",
    [switch]$SkipSeed,
    [switch]$IncludeSoak = $true,
    [string]$OnlyStages = ""
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$TargetsFile = Join-Path $RepoRoot "monitoring\prometheus\targets\perf-targets.json"
$OutDir = Join-Path $RepoRoot "performance-tests\results\$Phase"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Write-PerfTargets([string]$json) {
    [System.IO.File]::WriteAllText($TargetsFile, $json, $Utf8NoBom)
    try { Invoke-RestMethod -Method Post -Uri "http://localhost:9090/-/reload" -TimeoutSec 5 | Out-Null } catch { }
}

function Query-Prom([string]$promql) {
    $encoded = [Uri]::EscapeDataString($promql)
    try {
        $resp = Invoke-RestMethod -Uri "http://localhost:9090/api/v1/query?query=$encoded" -TimeoutSec 5
        if ($resp.status -eq "success" -and $resp.data.result.Count -gt 0) {
            return [double]$resp.data.result[0].value[1]
        }
    } catch { }
    return $null
}

function Parse-DockerStats() {
    $rows = @{}
    $raw = docker stats --no-stream --format "{{.Name}}|{{.CPUPerc}}|{{.MemUsage}}" smartbuy-perf-backend smartbuy-perf-mysql smartbuy-perf-frontend 2>$null
    foreach ($line in $raw) {
        $parts = $line -split '\|'
        if ($parts.Count -ge 3) {
            $rows[$parts[0].Trim()] = @{
                cpu = $parts[1].Trim()
                mem = $parts[2].Trim()
            }
        }
    }
    return $rows
}

function Capture-RuntimeTelemetry([string]$Tag, [string]$Window = "2m", $DuringStats = $null) {
    $cpuPeakPct = Query-Prom ("max_over_time(process_cpu_usage{job=`"smartbuy-perf-backend`"}[$Window]) * 100")
    $cpuAvgPct = Query-Prom ("avg_over_time(process_cpu_usage{job=`"smartbuy-perf-backend`"}[$Window]) * 100")
    $heapPeakMb = Query-Prom ("max_over_time(sum(jvm_memory_used_bytes{job=`"smartbuy-perf-backend`",area=`"heap`"})[$Window`:5s]) / 1048576")
    if ($null -eq $heapPeakMb) {
        $heapPeakMb = Query-Prom 'sum(jvm_memory_used_bytes{job="smartbuy-perf-backend",area="heap"}) / 1048576'
    }
    $heapMaxMb = Query-Prom 'sum(jvm_memory_max_bytes{job="smartbuy-perf-backend",area="heap"}) / 1048576'
    $hikariActivePeak = Query-Prom ("max_over_time(hikaricp_connections_active{job=`"smartbuy-perf-backend`"}[$Window])")
    $hikariMax = Query-Prom 'hikaricp_connections_max{job="smartbuy-perf-backend"}'
    $hikariPendingPeak = Query-Prom ("max_over_time(hikaricp_connections_pending{job=`"smartbuy-perf-backend`"}[$Window])")
    $aiP95Ms = Query-Prom ("histogram_quantile(0.95, sum by (le) (rate(smartbuy_recommendations_duration_seconds_bucket{job=`"smartbuy-perf-backend`"}[$Window]))) * 1000")
    $promRps = Query-Prom ("sum(rate(http_server_requests_seconds_count{job=`"smartbuy-perf-backend`"}[1m]))")

    $afterStats = Parse-DockerStats

    return [PSCustomObject]@{
        tag = $Tag
        timestamp = (Get-Date).ToString("o")
        prom_cpu_peak_pct = if ($null -ne $cpuPeakPct) { [Math]::Round($cpuPeakPct, 2) } else { $null }
        prom_cpu_avg_pct = if ($null -ne $cpuAvgPct) { [Math]::Round($cpuAvgPct, 2) } else { $null }
        prom_heap_peak_mb = if ($null -ne $heapPeakMb) { [Math]::Round($heapPeakMb, 2) } else { $null }
        prom_heap_max_mb = if ($null -ne $heapMaxMb) { [Math]::Round($heapMaxMb, 2) } else { $null }
        hikari_active_peak = $hikariActivePeak
        hikari_max = $hikariMax
        hikari_pending_peak = $hikariPendingPeak
        ai_p95_ms = if ($null -ne $aiP95Ms -and -not [double]::IsNaN($aiP95Ms)) { [Math]::Round($aiP95Ms, 2) } else { $null }
        prom_http_rps_1m = if ($null -ne $promRps -and -not [double]::IsNaN($promRps)) { [Math]::Round($promRps, 2) } else { $null }
        container_stats_peak = $DuringStats
        container_stats_post = $afterStats
    }
}

function Invoke-K6Stage([string]$Name, [string]$ScriptPath, [hashtable]$EnvVars = @{}) {
    Write-Host "`n=== [$Phase] Running $Name ($ScriptPath) ==="
    $envArgs = @()
    foreach ($k in $EnvVars.Keys) {
        $envArgs += "-e"
        $envArgs += "$k=$($EnvVars[$k])"
    }
    $summaryFile = "/results/$Phase/$Name.json"
    & docker compose -f docker-compose.perf.yml --env-file .env run --rm @envArgs k6 run --summary-export=$summaryFile $ScriptPath | Out-Host
    $exitCode = $LASTEXITCODE
    $statsSnap = Parse-DockerStats
    Start-Sleep -Seconds 6
    $telemetry = Capture-RuntimeTelemetry $Name "2m" $statsSnap
    $telemetry | Add-Member -NotePropertyName "k6_exit_code" -NotePropertyValue $exitCode
    return $telemetry
}

function Should-Run([string]$Name) {
    if ([string]::IsNullOrWhiteSpace($OnlyStages)) { return $true }
    $list = $OnlyStages -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ }
    return $list -contains $Name
}

try {
    $perfTargets = '[{"targets":["smartbuy-perf-backend:8080"],"labels":{"service":"smartbuy-perf-backend","phase":"' + $Phase + '"}}]'
    Write-PerfTargets $perfTargets
    Start-Sleep -Seconds 6

    if (-not $SkipSeed) {
        Write-Host "=== [$Phase] Seeding isolated smartbuy_perf_db ==="
        & docker compose -f docker-compose.perf.yml --env-file .env run --rm k6 run /scripts/seed.js | Out-Host
        if ($LASTEXITCODE -ne 0) { throw "Seeding failed" }
    }

    $telemetryList = @()
    if (Should-Run "smoke")       { $telemetryList += Invoke-K6Stage "smoke" "/scripts/smoke.js" }
    if (Should-Run "load-vu10")   { $telemetryList += Invoke-K6Stage "load-vu10" "/scripts/load-stages.js" @{ STAGE_PROFILE = "vu10" } }
    if (Should-Run "load-vu25")   { $telemetryList += Invoke-K6Stage "load-vu25" "/scripts/load-stages.js" @{ STAGE_PROFILE = "vu25" } }
    if (Should-Run "load-vu50")   { $telemetryList += Invoke-K6Stage "load-vu50" "/scripts/load-stages.js" @{ STAGE_PROFILE = "vu50" } }
    if (Should-Run "load-vu100")  { $telemetryList += Invoke-K6Stage "load-vu100" "/scripts/load-stages.js" @{ STAGE_PROFILE = "vu100" } }
    if (Should-Run "stress")      { $telemetryList += Invoke-K6Stage "stress" "/scripts/stress.js" }
    if (Should-Run "spike")       { $telemetryList += Invoke-K6Stage "spike" "/scripts/spike.js" }
    if ($IncludeSoak -and (Should-Run "soak")) {
        $telemetryList += Invoke-K6Stage "soak" "/scripts/soak.js" @{ SOAK_VUS = "30"; SOAK_DURATION = "90s" }
    }
    if (Should-Run "concurrency") { $telemetryList += Invoke-K6Stage "concurrency" "/scripts/concurrency.js" }

    $telemetryPath = Join-Path $OutDir "telemetry.json"
    $telemetryList | ConvertTo-Json -Depth 6 | Set-Content -Path $telemetryPath -Encoding UTF8
    Write-Host "`nTelemetry saved to $telemetryPath"
}
finally {
    Write-PerfTargets "[]"
}
