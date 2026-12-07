<#
.SYNOPSIS
    SmartBuy AI Isolated Database & Image Restoration Verification Script (Windows PowerShell)
.DESCRIPTION
    Restores a SmartBuy MySQL backup (.sql.gz) and optional product image archive into an
    ISOLATED verification database (never overwriting smartbuy_db), verifies schema and
    row counts, and cleans up temporary test artifacts cleanly.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$BackupFile,
    [string]$ImagesBackupFile = "",
    [string]$TargetDatabase = "smartbuy_restore_verify",
    [string]$ComposeFile = "docker-compose.yml",
    [switch]$KeepRestoredDb
)

$ErrorActionPreference = "Stop"

# Safety guard: NEVER allow overwriting the live business database
$protectedNames = @("smartbuy_db", $env:DB_NAME) | Where-Object { $_ }
if ($protectedNames -contains $TargetDatabase) {
    throw "SAFETY ABORT: Refusing to restore into protected live database '$TargetDatabase'."
}

if (-not ($TargetDatabase -match '^[a-zA-Z0-9_]+$')) {
    throw "Invalid target database name '$TargetDatabase'."
}

$resolvedSql = (Resolve-Path $BackupFile).Path
Write-Host "[1/4] Recreating isolated verification database '$TargetDatabase'..." -ForegroundColor Cyan
"DROP DATABASE IF EXISTS ``$TargetDatabase``; CREATE DATABASE ``$TargetDatabase`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" |
    docker compose -f $ComposeFile exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot'
if ($LASTEXITCODE -ne 0) { throw "Failed to initialize isolated database '$TargetDatabase'." }

Write-Host "[2/4] Restoring '$resolvedSql' into isolated '$TargetDatabase'..." -ForegroundColor Cyan
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = "docker"
$psi.Arguments = "compose -f `"$ComposeFile`" exec -T mysql sh -c `"gunzip -c | MYSQL_PWD=\`"`$MYSQL_ROOT_PASSWORD\`" mysql -uroot \`"$TargetDatabase\`"`""
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true

$proc = [System.Diagnostics.Process]::Start($psi)
$inStream = [System.IO.File]::OpenRead($resolvedSql)
try {
    $inStream.CopyTo($proc.StandardInput.BaseStream)
} finally {
    $inStream.Dispose()
    $proc.StandardInput.BaseStream.Close()
}
$stdoutText = $proc.StandardOutput.ReadToEnd()
$stderrText = $proc.StandardError.ReadToEnd()
$proc.WaitForExit()
if ($proc.ExitCode -ne 0) {
    throw "Failed to restore SQL dump into '$TargetDatabase' (ExitCode=$($proc.ExitCode)): $stderrText"
}

Write-Host "[3/4] Verifying restored tables, Flyway history, and record counts..." -ForegroundColor Cyan
$verifySql = @"
SELECT COUNT(*) AS flyway_migrations FROM flyway_schema_history WHERE success = 1;
SELECT
  (SELECT COUNT(*) FROM products) AS products,
  (SELECT COUNT(*) FROM users) AS users,
  (SELECT COUNT(*) FROM orders) AS orders;
"@
$verifySql | docker compose -f $ComposeFile exec -T mysql sh -c "MYSQL_PWD=`"`$MYSQL_ROOT_PASSWORD`" mysql -uroot `"$TargetDatabase`""

if ($ImagesBackupFile -and (Test-Path $ImagesBackupFile)) {
    Write-Host "[4/4] Verifying product image archive integrity..." -ForegroundColor Cyan
    $verifyImgDir = Join-Path $env:TEMP "smartbuy_img_restore_$(Get-Date -Format 'yyyyMMdd_HHmmss')"
    New-Item -ItemType Directory -Force -Path $verifyImgDir | Out-Null
    tar -xzf (Resolve-Path $ImagesBackupFile).Path -C $verifyImgDir
    $fileCount = (Get-ChildItem -Recurse -File $verifyImgDir).Count
    Write-Host "  Extracted product image files into isolated temp path: $fileCount file(s)"
    Remove-Item -Recurse -Force $verifyImgDir
} else {
    Write-Host "[4/4] Image archive check skipped (no -ImagesBackupFile supplied)." -ForegroundColor DarkGray
}

if (-not $KeepRestoredDb) {
    "DROP DATABASE IF EXISTS ``$TargetDatabase``;" |
        docker compose -f $ComposeFile exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot'
    Write-Host "Cleaned up temporary verification database '$TargetDatabase'." -ForegroundColor Green
} else {
    Write-Host "Retained isolated verification database '$TargetDatabase' (-KeepRestoredDb set)." -ForegroundColor Yellow
}
