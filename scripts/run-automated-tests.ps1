<#
.SYNOPSIS
    SmartBuy AI Backend Automated Test Runner
.DESCRIPTION
    Executes full Maven compilation, all JUnit 5 / MockMvc / Spring Boot integration tests,
    packages the application JAR, and optionally runs a live HTTP End-to-End workflow test
    against an isolated MySQL test database (smartbuy_test_db).
#>
param(
    [switch]$RunLiveE2E,
    [int]$TestPort = 8089,
    [string]$DbHost = "localhost",
    [int]$DbPort = 3306,
    [string]$DbName = "smartbuy_test_db",
    [string]$DbUsername = "root",
    [string]$DbPassword = $env:DB_PASSWORD,
    [string]$MavenCmd = "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd"
)

$ErrorActionPreference = "Stop"

function Resolve-Maven {
    if (Test-Path $MavenCmd) { return $MavenCmd }
    $cmd = Get-Command mvn -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "Maven executable not found. Pass -MavenCmd or add mvn to PATH."
}

$mvn = Resolve-Maven
Write-Host "=== [1/3] Running Maven Clean Compile & All Automated Tests ===" -ForegroundColor Cyan
& $mvn clean test
if ($LASTEXITCODE -ne 0) { throw "Maven test suite failed with exit code $LASTEXITCODE" }

Write-Host "=== [2/3] Packaging Application JAR ===" -ForegroundColor Cyan
& $mvn package -DskipTests=true
if ($LASTEXITCODE -ne 0) { throw "Maven package failed with exit code $LASTEXITCODE" }

if (-not $RunLiveE2E) {
    Write-Host "Automated unit, security, and Spring Boot integration tests passed. Pass -RunLiveE2E to also execute live HTTP E2E tests against $DbName." -ForegroundColor Green
    exit 0
}

if ([string]::IsNullOrWhiteSpace($DbPassword)) {
    throw "DB_PASSWORD environment variable or -DbPassword parameter is required for -RunLiveE2E."
}

if ($DbName -eq "smartbuy_db") {
    throw "Refusing to run destructive live E2E test setup against production/dev database 'smartbuy_db'. Use an isolated test database such as 'smartbuy_test_db'."
}

Write-Host "=== [3/3] Booting Backend on Port $TestPort Against Isolated Test DB ($DbName) ===" -ForegroundColor Cyan

# Ensure isolated test DB exists cleanly (NEVER modifies smartbuy_db!)
$mysqlExe = Get-ChildItem "C:\Program Files\MySQL" -Recurse -Filter "mysql.exe" -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
if ($mysqlExe) {
    & $mysqlExe -h $DbHost -P $DbPort -u $DbUsername "-p$DbPassword" -e "DROP DATABASE IF EXISTS $DbName; CREATE DATABASE $DbName;" | Out-Null
}

$jwtBytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($jwtBytes)
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:PORT = "$TestPort"
$env:DB_HOST = $DbHost
$env:DB_PORT = "$DbPort"
$env:DB_NAME = $DbName
$env:DB_USERNAME = $DbUsername
$env:DB_PASSWORD = $DbPassword
$env:JWT_SECRET = [Convert]::ToBase64String($jwtBytes)
$env:AUTH_AUTO_ACTIVATE_ON_REGISTER = "true"
$env:OTP_ENABLED = "false"
$env:DEV_ACTIVATION_KEY = ""
$env:ADMIN_BOOTSTRAP_EMAIL = "e2e-admin@smartbuy.ai"
$env:ADMIN_BOOTSTRAP_PASSWORD = "LiveE2eAdmin123!"
$env:ADMIN_BOOTSTRAP_FULL_NAME = "Live E2E Admin"
$env:ADMIN_BOOTSTRAP_PHONE = "9990001111"

$logOut = Join-Path $env:TEMP "smartbuy_e2e_out.log"
$logErr = Join-Path $env:TEMP "smartbuy_e2e_err.log"
$jarPath = Get-ChildItem "target\smartbuy-backend-*.jar" | Where-Object { $_.Name -notlike "*.original" } | Select-Object -First 1 -ExpandProperty FullName
$proc = Start-Process -FilePath "java" -ArgumentList "-jar", $jarPath -PassThru -NoNewWindow -RedirectStandardOutput $logOut -RedirectStandardError $logErr

$base = "http://localhost:$TestPort"
try {
    $ready = $false
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 1
        if ($proc.HasExited) { break }
        try {
            $h = Invoke-RestMethod -Uri "$base/actuator/health" -TimeoutSec 2
            if ($h.status -eq "UP") { $ready = $true; break }
        } catch {}
    }
    if (-not $ready) {
        if (Test-Path $logOut) { Get-Content $logOut -Tail 40 }
        if (Test-Path $logErr) { Get-Content $logErr -Tail 20 }
        throw "Backend failed to become healthy on port $TestPort"
    }

    Write-Host "1. Health & Swagger UI verified UP" -ForegroundColor Green
    $swagger = Invoke-WebRequest -Uri "$base/swagger-ui/index.html" -UseBasicParsing
    $apiDocs = Invoke-RestMethod -Uri "$base/v3/api-docs"
    if ($swagger.StatusCode -ne 200 -or -not $apiDocs.openapi) { throw "Swagger/OpenAPI verification failed" }

    # Admin login
    $adminLogin = Invoke-RestMethod -Uri "$base/api/auth/login" -Method POST -ContentType "application/json" -Body '{"email":"e2e-admin@smartbuy.ai","password":"LiveE2eAdmin123!"}'
    $adminHdr = @{ Authorization = "Bearer $($adminLogin.token)" }

    # Create Category, Brand, Product, Update Inventory
    $cat = (Invoke-RestMethod -Uri "$base/api/admin/categories" -Method POST -Headers $adminHdr -ContentType "application/json" -Body '{"name":"E2E Electronics","description":"Live test category"}').data
    $brand = (Invoke-RestMethod -Uri "$base/api/admin/brands" -Method POST -Headers $adminHdr -ContentType "application/json" -Body '{"name":"E2E Brand","description":"Live brand"}').data
    $prodBody = @{ sku = "LIVE-SKU-1"; name = "Live SmartBuy Headphones"; categoryId = $cat.id; brandId = $brand.id; price = 1500.00; discountPercentage = 10.00; initialStock = 5; tags = "wireless,audio" } | ConvertTo-Json
    $prod = (Invoke-RestMethod -Uri "$base/api/admin/products" -Method POST -Headers $adminHdr -ContentType "application/json" -Body $prodBody).data
    Invoke-RestMethod -Uri "$base/api/admin/inventory/$($prod.id)" -Method PATCH -Headers $adminHdr -ContentType "application/json" -Body '{"quantityChange":5,"reason":"E2E Restock"}' | Out-Null

    # Customer Direct Register & Login (dev profile auto-activates while keeping verification flags false)
    Invoke-RestMethod -Uri "$base/api/auth/register" -Method POST -ContentType "application/json" -Body '{"fullName":"Live Customer","email":"e2e-customer@smartbuy.ai","phoneNumber":"9876509876","password":"CustLive123!"}' | Out-Null
    $custLogin = Invoke-RestMethod -Uri "$base/api/auth/login" -Method POST -ContentType "application/json" -Body '{"email":"e2e-customer@smartbuy.ai","password":"CustLive123!"}'
    $custHdr = @{ Authorization = "Bearer $($custLogin.token)" }

    # Browse, Add Address, Add to Cart, Checkout COD
    $catalog = (Invoke-RestMethod -Uri "$base/api/products?inStockOnly=true").data
    if ($catalog.totalElements -lt 1) { throw "Expected created product in catalog" }
    $addr = (Invoke-RestMethod -Uri "$base/api/customers/me/addresses" -Method POST -Headers $custHdr -ContentType "application/json" -Body '{"recipientName":"Live Customer","phoneNumber":"9876509876","addressLine1":"10 MG Road","city":"Bengaluru","state":"Karnataka","postalCode":"560001","default":true}').data
    Invoke-RestMethod -Uri "$base/api/cart/items" -Method POST -Headers $custHdr -ContentType "application/json" -Body "{`"productId`":$($prod.id),`"quantity`":2}" | Out-Null

    $orderHdr = @{ Authorization = "Bearer $($custLogin.token)"; "X-Idempotency-Key" = [guid]::NewGuid().ToString() }
    $order = (Invoke-RestMethod -Uri "$base/api/orders/checkout" -Method POST -Headers $orderHdr -ContentType "application/json" -Body "{`"deliveryAddressId`":$($addr.id),`"paymentMethod`":`"COD`"}").data
    if ($order.status -ne "CONFIRMED") { throw "Expected CONFIRMED COD order" }

    # Shipment, Delivery Tracking, Complaint & Admin Response, Analytics
    $ship = (Invoke-RestMethod -Uri "$base/api/admin/shipments" -Method POST -Headers $adminHdr -ContentType "application/json" -Body "{`"orderId`":$($order.id),`"carrierName`":`"SmartBuy Express`",`"estimatedDeliveryDays`":2}").data
    Invoke-RestMethod -Uri "$base/api/admin/shipments/$($ship.id)/status" -Method PATCH -Headers $adminHdr -ContentType "application/json" -Body '{"status":"DELIVERED","location":"Bengaluru","description":"Delivered"}' | Out-Null
    $track = (Invoke-RestMethod -Uri "$base/api/orders/$($order.id)/tracking" -Headers $custHdr).data
    if ($track.status -ne "DELIVERED") { throw "Expected DELIVERED shipment tracking" }

    $cmp = (Invoke-RestMethod -Uri "$base/api/complaints" -Method POST -Headers $custHdr -ContentType "application/json" -Body "{`"orderId`":$($order.id),`"category`":`"GENERAL`",`"title`":`"Packaging query`",`"description`":`"Checking box condition`"}").data
    Invoke-RestMethod -Uri "$base/api/admin/complaints/$($cmp.id)/messages" -Method POST -Headers $adminHdr -ContentType "application/json" -Body '{"message":"Inspected and noted."}' | Out-Null

    $dash = (Invoke-RestMethod -Uri "$base/api/admin/dashboard" -Headers $adminHdr).data
    if ($dash.totalRevenue -le 0) { throw "Expected positive revenue on admin dashboard after COD delivery" }

    Write-Host "2. Live HTTP E2E Workflow against MySQL ($DbName) PASSED! Revenue=$($dash.totalRevenue), Orders=$($dash.totalOrders)" -ForegroundColor Green
} finally {
    if ($proc -and -not $proc.HasExited) {
        Stop-Process -Id $proc.Id -Force
    }
}
