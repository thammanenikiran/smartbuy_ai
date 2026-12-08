<#
.SYNOPSIS
    SmartBuy AI MySQL + Persistent Product Image Backup Script (Windows PowerShell)
.DESCRIPTION
    Creates compressed, integrity-tested, checksum-verified backups of the SmartBuy AI MySQL 8.0 database
    (--single-transaction snapshot) and persistent Docker product_images volume outside container filesystems,
    updates Prometheus backup observability metrics, logs safely (zero passwords), applies ACLs, and prunes
    expired backups per configurable retention (default: 7 days).
.EXAMPLE
    .\scripts\backup-smartbuy.ps1
    .\scripts\backup-smartbuy.ps1 -BackupDir "D:\SmartBuyBackups" -RetentionDays 7
#>
[CmdletBinding()]
param(
    [string]$BackupDir = $(if ($env:BACKUP_DIR) { $env:BACKUP_DIR } else { ".\backups" }),
    [int]$RetentionDays = $(if ($env:BACKUP_RETENTION_DAYS) { [int]$env:BACKUP_RETENTION_DAYS } else { 7 }),
    [string]$ComposeFile = "docker-compose.yml",
    [string]$ImageVolume = $(if ($env:IMAGES_VOLUME_NAME) { $env:IMAGES_VOLUME_NAME } else { "smartbuy_backend_product_images" }),
    [string]$MetricsFile = ".\monitoring\metrics\backup.prom"
)

$ErrorActionPreference = "Stop"
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$epochNow = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()

$resolvedBackupDir = if ([System.IO.Path]::IsPathRooted($BackupDir)) {
    [System.IO.Path]::GetFullPath($BackupDir)
} else {
    [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $BackupDir))
}
$dbBackupDir = Join-Path $resolvedBackupDir "mysql"
$imgBackupDir = Join-Path $resolvedBackupDir "images"
$logFile = Join-Path $resolvedBackupDir "backup.log"

New-Item -ItemType Directory -Force -Path $dbBackupDir, $imgBackupDir | Out-Null

$resolvedMetrics = if ([System.IO.Path]::IsPathRooted($MetricsFile)) {
    [System.IO.Path]::GetFullPath($MetricsFile)
} else {
    [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $MetricsFile))
}
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $resolvedMetrics) | Out-Null

function Read-ExistingMetricValues {
    param([string]$Path)
    $prevSuccessTs = 0
    $prevFailCount = 0
    if (Test-Path $Path) {
        foreach ($line in Get-Content $Path) {
            if ($line -match '^smartbuy_backup_last_success_timestamp_seconds\s+(\d+)') { $prevSuccessTs = [long]$Matches[1] }
            if ($line -match '^smartbuy_backup_failure_total\s+(\d+)') { $prevFailCount = [long]$Matches[1] }
        }
    }
    return @{ SuccessTs = $prevSuccessTs; Failures = $prevFailCount }
}

function Write-BackupMetrics {
    param([string]$Path, [int]$Status, [long]$SuccessTs, [long]$FailTotal, [double]$DurationSec)
    $tmpPath = "$Path.tmp"
    $lines = @(
        "# HELP smartbuy_backup_last_status Last database backup run outcome (1 = success, 0 = failure)"
        "# TYPE smartbuy_backup_last_status gauge"
        "smartbuy_backup_last_status $Status"
        "# HELP smartbuy_backup_last_success_timestamp_seconds Unix epoch seconds of last successful backup"
        "# TYPE smartbuy_backup_last_success_timestamp_seconds gauge"
        "smartbuy_backup_last_success_timestamp_seconds $SuccessTs"
        "# HELP smartbuy_backup_failure_total Total database backup failures recorded"
        "# TYPE smartbuy_backup_failure_total counter"
        "smartbuy_backup_failure_total $FailTotal"
        "# HELP smartbuy_backup_duration_seconds Duration of last backup execution in seconds"
        "# TYPE smartbuy_backup_duration_seconds gauge"
        ("smartbuy_backup_duration_seconds {0:F2}" -f $DurationSec)
    )
    [System.IO.File]::WriteAllText($tmpPath, ($lines -join "`n") + "`n", (New-Object System.Text.UTF8Encoding($false)))
    Move-Item -Force -Path $tmpPath -Destination $Path
}

$prev = Read-ExistingMetricValues -Path $resolvedMetrics

try {
    $sqlGzPath = Join-Path $dbBackupDir "smartbuy_db_$timestamp.sql.gz"
    $imgTarPath = Join-Path $imgBackupDir "smartbuy_images_$timestamp.tar.gz"
    $manifestPath = Join-Path $resolvedBackupDir "backup_manifest_$timestamp.txt"

    Write-Host "[1/5] Verifying running MySQL container health..." -ForegroundColor Cyan
    $mysqlCid = (docker compose -f $ComposeFile ps -q mysql 2>$null).Trim()
    if (-not $mysqlCid) {
        throw "MySQL container is not running for compose file '$ComposeFile'."
    }
    $mysqlState = (docker inspect --format '{{.State.Health.Status}}' $mysqlCid 2>$null).Trim()
    if ($mysqlState -and $mysqlState -ne "healthy") {
        throw "MySQL container is not healthy (status=$mysqlState)."
    }

    Write-Host "[2/5] Creating compressed MySQL dump -> $sqlGzPath" -ForegroundColor Cyan
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = "docker"
    $psi.Arguments = "compose -f `"$ComposeFile`" exec -T mysql sh"
    $psi.UseShellExecute = $false
    $psi.RedirectStandardInput = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true

    $proc = [System.Diagnostics.Process]::Start($psi)
    $shellCmd = 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --triggers --events --set-gtid-purged=OFF "$MYSQL_DATABASE" | gzip -c'
    $proc.StandardInput.Write($shellCmd + "`n")
    $proc.StandardInput.Close()

    $outStream = [System.IO.File]::Create($sqlGzPath)
    try {
        $proc.StandardOutput.BaseStream.CopyTo($outStream)
    } finally {
        $outStream.Dispose()
    }
    $stderrText = $proc.StandardError.ReadToEnd()
    $proc.WaitForExit()

    if ($proc.ExitCode -ne 0 -or -not (Test-Path $sqlGzPath) -or (Get-Item $sqlGzPath).Length -lt 100) {
        if (Test-Path $sqlGzPath) { Remove-Item -Force $sqlGzPath }
        throw "MySQL backup failed (ExitCode=$($proc.ExitCode)): $($stderrText -replace 'MYSQL_PWD=[^\s]+','MYSQL_PWD=***')"
    }

    Write-Host "[3/5] Backing up persistent product image volume ($ImageVolume) -> $imgTarPath" -ForegroundColor Cyan
    $volExists = (docker volume ls --quiet --filter "name=^${ImageVolume}$").Trim()
    if ($volExists) {
        docker run --rm `
            -v "${ImageVolume}:/source:ro" `
            -v "${imgBackupDir}:/backup" `
            alpine:3.21 `
            tar -czf "/backup/smartbuy_images_$timestamp.tar.gz" -C /source . | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "Product images volume backup failed."
        }
    } else {
        $emptyDir = Join-Path $env:TEMP "sb_empty_$timestamp"
        New-Item -ItemType Directory -Force -Path $emptyDir | Out-Null
        tar -czf $imgTarPath -C $emptyDir .
        Remove-Item -Recurse -Force $emptyDir
    }

    Write-Host "[4/5] Verifying archive integrity (gzip & tar) and SHA-256 checksums..." -ForegroundColor Cyan
    # Verify gzip stream integrity via .NET GZipStream decompression check
    $fsIn = [System.IO.File]::OpenRead($sqlGzPath)
    try {
        $gz = New-Object System.IO.Compression.GZipStream($fsIn, [System.IO.Compression.CompressionMode]::Decompress)
        $buf = New-Object byte[] 8192
        $totalBytes = 0
        while (($read = $gz.Read($buf, 0, $buf.Length)) -gt 0) { $totalBytes += $read }
        $gz.Dispose()
        if ($totalBytes -lt 200) { throw "Decompressed SQL payload too small ($totalBytes bytes)." }
    } finally {
        $fsIn.Dispose()
    }
    tar -tzf $imgTarPath | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Image archive tar integrity verification failed." }

    $dbHash = (Get-FileHash -Algorithm SHA256 -Path $sqlGzPath).Hash
    $imgHash = (Get-FileHash -Algorithm SHA256 -Path $imgTarPath).Hash

    @(
        "timestamp=$timestamp"
        "db_archive=$(Split-Path -Leaf $sqlGzPath)"
        "db_sha256=$dbHash"
        "images_archive=$(Split-Path -Leaf $imgTarPath)"
        "images_sha256=$imgHash"
    ) | Set-Content -Path $manifestPath -Encoding UTF8

    Write-Host "[5/5] Restricting ACLs, pruning > $RetentionDays day(s), and updating Prometheus metrics..." -ForegroundColor Cyan
    $currentUser = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
    foreach ($f in @($sqlGzPath, $imgTarPath, $manifestPath)) {
        icacls $f /inheritance:r /grant:r "${currentUser}:(F)" "BUILTIN\Administrators:(F)" | Out-Null
    }

    $cutoff = (Get-Date).AddDays(-$RetentionDays)
    $pruned = 0
    Get-ChildItem -Path $resolvedBackupDir -Recurse -File | Where-Object {
        $_.Name -ne "backup.log" -and $_.LastWriteTime -lt $cutoff
    } | ForEach-Object {
        Remove-Item -Force $_.FullName
        $pruned++
    }

    $sw.Stop()
    Write-BackupMetrics -Path $resolvedMetrics -Status 1 -SuccessTs $epochNow -FailTotal $prev.Failures -DurationSec $sw.Elapsed.TotalSeconds
    Add-Content -Path $logFile -Value ("$(Get-Date -Format o) [OK] timestamp=$timestamp db_bytes=$((Get-Item $sqlGzPath).Length) pruned=$pruned duration_s=$([math]::Round($sw.Elapsed.TotalSeconds,2))")

    Write-Host "Backup complete!" -ForegroundColor Green
    Write-Host "  DB Archive     : $sqlGzPath (SHA256: $dbHash)"
    Write-Host "  Images Archive : $imgTarPath (SHA256: $imgHash)"
    Write-Host "  Manifest       : $manifestPath"
    Write-Host "  Metrics File   : $resolvedMetrics (status=1)"
    Write-Host "  Pruned Expired : $pruned file(s) older than $RetentionDays day(s)"
} catch {
    $sw.Stop()
    $errMsg = $_.Exception.Message -replace '(?i)(password|passwd|pwd|secret|token)=[^\s;]+','$1=***'
    $newFailTotal = $prev.Failures + 1
    Write-BackupMetrics -Path $resolvedMetrics -Status 0 -SuccessTs $prev.SuccessTs -FailTotal $newFailTotal -DurationSec $sw.Elapsed.TotalSeconds
    Add-Content -Path $logFile -Value ("$(Get-Date -Format o) [FAILURE] timestamp=$timestamp error=`"$errMsg`" fail_total=$newFailTotal")
    throw $errMsg
}
