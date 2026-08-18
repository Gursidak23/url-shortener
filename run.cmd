@echo off
REM Starts the URL Shortener with the no-Docker default (embedded PostgreSQL,
REM in-memory rate limiter, synchronous analytics). No Docker, no external
REM services. Runs from cmd.exe, so it is not affected by PowerShell's
REM script execution policy. Double-click it or run `run.cmd` from a terminal.
setlocal
cd /d "%~dp0"

echo Starting URL Shortener (no Docker, embedded PostgreSQL)...
echo The first run downloads a small PostgreSQL binary; later runs are fast.
echo First boot takes ~30s. When you see "Started UrlShortenerApplication",
echo open http://localhost:8080 in your browser.
echo.

call mvn spring-boot:run "-Dspring-boot.run.profiles=local"
