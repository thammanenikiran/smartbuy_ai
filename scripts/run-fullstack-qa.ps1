<#
.SYNOPSIS
    SmartBuy AI Reusable Full-Stack QA Automation Runner
.DESCRIPTION
    Executes:
      1. Maven Backend Unit, Security & Integration Suite (mvn test)
      2. Optional Isolated MySQL Test DB Provisioning (when -UseMysql and -DbPassword are supplied)
      3. Full Playwright Chromium E2E, AI Recommendation, Security & Responsive Suite (HTML + Trace/Screenshot reports)
      4. Concurrent HTTP & Database Performance Benchmark
.EXAMPLE
    .\scripts\run-fullstack-qa.ps1
    .\scripts\run-fullstack-qa.ps1 -UseMysql -DbPassword "<password>"
#>
param(
    [switch]$UseMysql,
    [string]$DbHost = "localhost",
    [int]$DbPort = 3306,
    [string]$DbName = "smartbuy_test_db",
    [string]$DbUsername = "root",
    [string]$DbPassword = $env:DB_PASSWORD,
    [string]$MavenCmd = "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$E2EDir = Join-Path $RepoRoot "e2e-tests"

Write-Host "=== [1/4] Packaging & Running Backend Maven Suite ===" -ForegroundColor Cyan
Set-Location $RepoRoot
& $MavenCmd test
if ($LASTEXITCODE -ne 0) { throw "Maven test suite failed." }
& $MavenCmd package -DskipTests=true
if ($LASTEXITCODE -ne 0) { throw "Maven package failed." }

if ($UseMysql) {
    if ([string]::IsNullOrWhiteSpace($DbPassword)) {
        throw "MySQL mode requires -DbPassword or `$env:DB_PASSWORD."
    }
    if ($DbName -eq "smartbuy_db") {
        throw "Refusing destructive E2E execution against business database 'smartbuy_db'."
    }

    Write-Host "=== [2/4] Provisioning Isolated MySQL Test Database ($DbName) ===" -ForegroundColor Cyan
    $mysqlExe = Get-ChildItem "C:\Program Files\MySQL" -Recurse -Filter "mysql.exe" -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
    if (-not $mysqlExe) { throw "mysql.exe not found." }

    & $mysqlExe -h $DbHost -P $DbPort -u $DbUsername "-p$DbPassword" -e "DROP DATABASE IF EXISTS $DbName; CREATE DATABASE $DbName CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
    if ($LASTEXITCODE -ne 0) { throw "Failed to initialize MySQL test DB $DbName." }

    $env:E2E_USE_MYSQL = "true"
    $env:DB_HOST = $DbHost
    $env:DB_PORT = "$DbPort"
    $env:DB_NAME = $DbName
    $env:DB_USERNAME = $DbUsername
    $env:DB_PASSWORD = $DbPassword
} else {
    Write-Host "=== [2/4] Running in Isolated In-Memory H2 (MySQL Compatibility Mode) ===" -ForegroundColor Yellow
    $env:E2E_USE_MYSQL = "false"
}

$jwtBytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($jwtBytes)
$env:JWT_SECRET = [Convert]::ToBase64String($jwtBytes)

Set-Location $E2EDir
if (-not (Test-Path (Join-Path $E2EDir "node_modules"))) {
    npm install
}

Write-Host "=== [3/4] Running Playwright E2E, AI, Security & Responsive Suite ===" -ForegroundColor Cyan
npx playwright test
$pwExit = $LASTEXITCODE

Write-Host "=== [4/4] Running Concurrent Load & Latency Benchmark ===" -ForegroundColor Cyan
node helpers/perf-benchmark.js
$perfExit = $LASTEXITCODE

Write-Host "Playwright HTML Report: $(Join-Path $E2EDir 'playwright-report\index.html')" -ForegroundColor Green
if ($pwExit -ne 0 -or $perfExit -ne 0) {
    exit 1
}
