<#
.SYNOPSIS
    SmartBuy AI Disaster Recovery Restoration Script (Windows PowerShell)
.DESCRIPTION
    Supports safe isolated restoration (default TargetDatabase=smartbuy_restore_verify) AND
    controlled disaster recovery to an existing database ONLY when both -AllowExistingOverwrite
    and explicit interactive confirmation ("RESTORE <TargetDatabase>") are supplied.
    Verifies archive integrity, restores SQL & optional product images, and validates table/row counts.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$BackupFile,
    [string]$ImagesBackupFile = "",
    [string]$TargetDatabase = "smartbuy_restore_verify",
    [string]$ComposeFile = "docker-compose.yml",
    [string]$ImageVolume = $(if ($env:IMAGES_VOLUME_NAME) { $env:IMAGES_VOLUME_NAME } else { "smartbuy_backend_product_images" }),
    [switch]$AllowExistingOverwrite,
    [switch]$KeepRestoredDb
)

$ErrorActionPreference = "Stop"

if (-not ($TargetDatabase -match '^[a-zA-Z0-9_]+$')) {
    throw "Invalid target database identifier '$TargetDatabase'."
}

$resolvedSql = (Resolve-Path $BackupFile).Path
$protectedNames = @("smartbuy_db", $env:DB_NAME) | Where-Object { $_ } | Select-Object -Unique
$isProtected = ($protectedNames -contains $TargetDatabase)

# Check if database already exists
$existsRaw = "SHOW DATABASES LIKE '$TargetDatabase';" | docker compose -f $ComposeFile exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -N -uroot'
$existsOut = ($existsRaw | Out-String).Trim()
$dbAlreadyExists = ($existsOut -eq $TargetDatabase)

if ($isProtected -or $dbAlreadyExists) {
    if (-not $AllowExistingOverwrite) {
        throw "SAFETY ABORT: Target database '$TargetDatabase' is protected or already exists. Pass -AllowExistingOverwrite and confirm interactively to proceed, or use an isolated verification DB name."
    }
    Write-Warning "DESTRUCTIVE ACTION REQUESTED: You are about to restore into existing database '$TargetDatabase'."
    $confirm = Read-Host "Type 'RESTORE $TargetDatabase' to confirm overwriting '$TargetDatabase'"
    if ($confirm -ne "RESTORE $TargetDatabase") {
        throw "Confirmation mismatch. Restoration aborted cleanly with zero changes."
    }
}

Write-Host "[1/5] Verifying gzip integrity of '$resolvedSql'..." -ForegroundColor Cyan
$fsIn = [System.IO.File]::OpenRead($resolvedSql)
try {
    $gz = New-Object System.IO.Compression.GZipStream($fsIn, [System.IO.Compression.CompressionMode]::Decompress)
    $buf = New-Object byte[] 8192
    $bytesRead = 0
    while (($n = $gz.Read($buf, 0, $buf.Length)) -gt 0) { $bytesRead += $n }
    $gz.Dispose()
    if ($bytesRead -lt 200) { throw "Backup archive appears invalid or empty ($bytesRead bytes)." }
} finally {
    $fsIn.Dispose()
}

Write-Host "[2/5] Preparing target database '$TargetDatabase'..." -ForegroundColor Cyan
"DROP DATABASE IF EXISTS ``$TargetDatabase``; CREATE DATABASE ``$TargetDatabase`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" |
    docker compose -f $ComposeFile exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot'
if ($LASTEXITCODE -ne 0) { throw "Failed creating database '$TargetDatabase'." }

Write-Host "[3/5] Restoring SQL dump into '$TargetDatabase'..." -ForegroundColor Cyan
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
$stderrText = $proc.StandardError.ReadToEnd()
$proc.WaitForExit()
if ($proc.ExitCode -ne 0) {
    throw "Restore failed (ExitCode=$($proc.ExitCode)): $($stderrText -replace 'MYSQL_PWD=[^\s]+','MYSQL_PWD=***')"
}

Write-Host "[4/5] Verifying table count, Flyway migrations, and key business records..." -ForegroundColor Cyan
$verifySql = @"
SELECT COUNT(*) AS table_count FROM information_schema.tables WHERE table_schema = '$TargetDatabase';
SELECT COUNT(*) AS flyway_migrations FROM flyway_schema_history WHERE success = 1;
SELECT
  (SELECT COUNT(*) FROM products) AS products,
  (SELECT COUNT(*) FROM users) AS users,
  (SELECT COUNT(*) FROM orders) AS orders,
  (SELECT COUNT(*) FROM categories) AS categories;
"@
$verifySql | docker compose -f $ComposeFile exec -T mysql sh -c "MYSQL_PWD=`"`$MYSQL_ROOT_PASSWORD`" mysql -uroot `"$TargetDatabase`""

if ($ImagesBackupFile -and (Test-Path $ImagesBackupFile)) {
    Write-Host "[5/5] Restoring/verifying product image archive..." -ForegroundColor Cyan
    $resolvedImg = (Resolve-Path $ImagesBackupFile).Path
    if ($isProtected -and $AllowExistingOverwrite) {
        $imgDir = Split-Path -Parent $resolvedImg
        $imgName = Split-Path -Leaf $resolvedImg
        docker run --rm -v "${ImageVolume}:/target" -v "${imgDir}:/backup:ro" alpine:3.21 sh -c "rm -rf /target/* && tar -xzf /backup/$imgName -C /target"
    } else {
        $tmpImg = Join-Path $env:TEMP "smartbuy_dr_img_$(Get-Date -Format 'yyyyMMdd_HHmmss')"
        New-Item -ItemType Directory -Force -Path $tmpImg | Out-Null
        tar -xzf $resolvedImg -C $tmpImg
        Write-Host "  Verified product image extraction in isolated folder: $((Get-ChildItem -Recurse -File $tmpImg).Count) file(s)"
        Remove-Item -Recurse -Force $tmpImg
    }
}

if (-not $isProtected -and -not $KeepRestoredDb) {
    "DROP DATABASE IF EXISTS ``$TargetDatabase``;" |
        docker compose -f $ComposeFile exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot'
    Write-Host "Dropped isolated test database '$TargetDatabase'." -ForegroundColor Green
}
