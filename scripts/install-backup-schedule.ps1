<#
.SYNOPSIS
    Configures automated daily 02:00 AM IST SmartBuy AI database & image backup task on Windows Task Scheduler.
.EXAMPLE
    .\scripts\install-backup-schedule.ps1 -DryRun
    .\scripts\install-backup-schedule.ps1
#>
[CmdletBinding()]
param(
    [string]$TaskName = "SmartBuyAI-DailyBackup-0200IST",
    [string]$ProjectRoot = (Get-Location).Path,
    [int]$RetentionDays = 7,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"

# Compute 02:00 AM IST trigger time in current local OS timezone
$istZone = [System.TimeZoneInfo]::FindSystemTimeZoneById("India Standard Time")
$nowIst = [System.TimeZoneInfo]::ConvertTimeFromUtc([DateTime]::UtcNow, $istZone)
$istTarget = New-Object DateTime($nowIst.Year, $nowIst.Month, $nowIst.Day, 2, 0, 0, [DateTimeKind]::Unspecified)
$utcTarget = [System.TimeZoneInfo]::ConvertTimeToUtc($istTarget, $istZone)
$localTriggerTime = [System.TimeZoneInfo]::ConvertTimeFromUtc($utcTarget, [System.TimeZoneInfo]::Local)
$triggerTimeStr = $localTriggerTime.ToString("HH:mm")

$scriptPath = Join-Path $ProjectRoot "scripts\backup-smartbuy.ps1"
if (-not (Test-Path $scriptPath)) {
    throw "Backup script not found at $scriptPath"
}

$cmdArgs = "-NoProfile -ExecutionPolicy Bypass -File `"$scriptPath`" -RetentionDays $RetentionDays"
Write-Host "Task Name          : $TaskName"
Write-Host "Target Schedule    : Daily 02:00 AM IST (Local host trigger: $triggerTimeStr)"
Write-Host "Working Directory  : $ProjectRoot"
Write-Host "Command            : powershell.exe $cmdArgs"

if ($DryRun) {
    Write-Host "[DryRun] Scheduled task NOT registered." -ForegroundColor Yellow
    return
}

$action = New-ScheduledTaskAction -Execute "powershell.exe" -Argument $cmdArgs -WorkingDirectory $ProjectRoot
$trigger = New-ScheduledTaskTrigger -Daily -At $localTriggerTime
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings -Force | Out-Null
Write-Host "Scheduled task '$TaskName' registered successfully." -ForegroundColor Green
