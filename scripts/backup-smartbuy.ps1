<#
.SYNOPSIS
    SmartBuy AI MySQL + Persistent Product Image Backup Script (Windows PowerShell)
.DESCRIPTION
    Creates compressed, checksum-verified backups of the SmartBuy AI MySQL 8.0 database
    (consistent --single-transaction snapshot) and the persistent Docker product_images volume
    outside container filesystems, applies restrictive ACLs, and prunes expired backups.
.EXAMPLE
    .\scripts\backup-smartbuy.ps1
    .\scripts\backup-smartbuy.ps1 -BackupDir "D:\SmartBuyBackups" -RetentionDays 30
#>
[CmdletBinding()]
param(
    [string]$BackupDir = $(if ($env:BACKUP_DIR) { $env:BACKUP_DIR } else { ".\backups" }),
    [int]$RetentionDays = $(if ($env:BACKUP_RETENTION_DAYS) { [int]$env:BACKUP_RETENTION_DAYS } else { 14 }),
    [string]$ComposeFile = "docker-compose.yml",
    [string]$ImageVolume = $(if ($env:IMAGES_VOLUME_NAME) { $env:IMAGES_VOLUME_NAME } else { "smartbuy_backend_product_images" })
)

$ErrorActionPreference = "Stop"

$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$resolvedBackupDir = [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $BackupDir))
$dbBackupDir = Join-Path $resolvedBackupDir "mysql"
$imgBackupDir = Join-Path $resolvedBackupDir "images"

New-Item -ItemType Directory -Force -Path $dbBackupDir, $imgBackupDir | Out-Null

$sqlGzPath = Join-Path $dbBackupDir "smartbuy_db_$timestamp.sql.gz"
$imgTarPath = Join-Path $imgBackupDir "smartbuy_images_$timestamp.tar.gz"
$manifestPath = Join-Path $resolvedBackupDir "backup_manifest_$timestamp.txt"

Write-Host "[1/4] Verifying running MySQL container health..." -ForegroundColor Cyan
$mysqlCid = (docker compose -f $ComposeFile ps -q mysql).Trim()
if (-not $mysqlCid) {
    throw "MySQL container is not running for compose file '$ComposeFile'."
}

Write-Host "[2/4] Creating consistent compressed MySQL dump -> $sqlGzPath" -ForegroundColor Cyan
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
    throw "MySQL backup failed (ExitCode=$($proc.ExitCode)): $stderrText"
}

Write-Host "[3/4] Backing up persistent product image volume ($ImageVolume) -> $imgTarPath" -ForegroundColor Cyan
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
    Write-Warning "Volume '$ImageVolume' not initialized yet; creating empty placeholder archive."
    $emptyDir = Join-Path $env:TEMP "sb_empty_$timestamp"
    New-Item -ItemType Directory -Force -Path $emptyDir | Out-Null
    tar -czf $imgTarPath -C $emptyDir .
    Remove-Item -Recurse -Force $emptyDir
}

Write-Host "[4/4] Computing SHA-256 checksums, tightening ACLs, and applying $RetentionDays-day retention..." -ForegroundColor Cyan
$dbHash = (Get-FileHash -Algorithm SHA256 -Path $sqlGzPath).Hash
$imgHash = (Get-FileHash -Algorithm SHA256 -Path $imgTarPath).Hash

@(
    "timestamp=$timestamp"
    "db_archive=$(Split-Path -Leaf $sqlGzPath)"
    "db_sha256=$dbHash"
    "images_archive=$(Split-Path -Leaf $imgTarPath)"
    "images_sha256=$imgHash"
) | Set-Content -Path $manifestPath -Encoding UTF8

# Restrict NTFS permissions on backup files to current Windows user + Administrators only
$currentUser = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
foreach ($f in @($sqlGzPath, $imgTarPath, $manifestPath)) {
    icacls $f /inheritance:r /grant:r "${currentUser}:(F)" "BUILTIN\Administrators:(F)" | Out-Null
}

$cutoff = (Get-Date).AddDays(-$RetentionDays)
$pruned = 0
Get-ChildItem -Path $resolvedBackupDir -Recurse -File | Where-Object { $_.LastWriteTime -lt $cutoff } | ForEach-Object {
    Remove-Item -Force $_.FullName
    $pruned++
}

Write-Host "Backup complete!" -ForegroundColor Green
Write-Host "  DB Archive     : $sqlGzPath (SHA256: $dbHash)"
Write-Host "  Images Archive : $imgTarPath (SHA256: $imgHash)"
Write-Host "  Manifest       : $manifestPath"
Write-Host "  Pruned Expired : $pruned file(s) older than $RetentionDays day(s)"
