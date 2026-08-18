#!/usr/bin/env pwsh
# Starts the URL Shortener with the no-Docker 'local' profile:
# embedded PostgreSQL, in-memory rate limiter, synchronous analytics.
# No Docker and no external services required.

$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $scriptDir

$AppUrl = if ($env:APP_URL) { $env:APP_URL } else { "http://localhost:8080" }
$OpenBrowser = if ($env:OPEN_BROWSER) { $env:OPEN_BROWSER } else { "true" }

Write-Host "Starting URL Shortener (profile: local, no Docker)..." -ForegroundColor Cyan
Write-Host "The first run downloads a small PostgreSQL binary; later runs are fast." -ForegroundColor DarkGray

# Best-effort: open the tester UI once the app reports healthy.
if ($OpenBrowser -eq "true") {
    Start-Job -ScriptBlock {
        param($url)
        for ($i = 0; $i -lt 180; $i++) {
            try {
                $resp = Invoke-WebRequest -Uri "$url/actuator/health" -UseBasicParsing -TimeoutSec 2
                if ($resp.StatusCode -eq 200) { Start-Process $url; break }
            } catch { Start-Sleep -Seconds 1 }
        }
    } -ArgumentList $AppUrl | Out-Null
}

# Use the Maven wrapper if present, otherwise the system Maven.
$mvnCmd = if (Test-Path (Join-Path $scriptDir "mvnw.cmd")) { Join-Path $scriptDir "mvnw.cmd" } else { "mvn" }

& $mvnCmd spring-boot:run "-Dspring-boot.run.profiles=local"
