@echo off
REM ============================================================
REM  Ragini Diagnostic - Web App (Vite dev server)
REM
REM  Run this on the same Windows PC as the server.exe.
REM  After it boots, the React UI is reachable from any device
REM  on the LAN at:  http://<this-pc-ip>:3000/
REM ============================================================

setlocal
set HERE=%~dp0
set ROOT=%HERE%..

echo.
echo =====================================================
echo   Ragini Diagnostic - Web App (dev server)
echo =====================================================
echo.

REM Check Node.js
where node >nul 2>&1
if errorlevel 1 (
    echo  ERROR: Node.js is not installed.
    echo  Download the LTS installer from: https://nodejs.org/
    echo.
    pause
    exit /b 1
)

REM Install dependencies on first run
if not exist "%ROOT%\node_modules" (
    echo  First run - installing dependencies (~1-2 minutes)...
    echo.
    cd /d "%ROOT%"
    call npm install --no-audit --no-fund
    if errorlevel 1 (
        echo.
        echo  Dependency install failed. Fix the errors above and retry.
        pause
        exit /b 1
    )
    echo.
)

REM Show every IPv4 address on this PC so you know which URL to open
echo  This PC's LAN addresses (open one of these from any LAN device):
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /R /C:"IPv4"') do (
    for /f "tokens=* delims= " %%b in ("%%a") do echo      http://%%b:3000
)
echo      http://localhost:3000   (from this PC only)
echo.
echo  Stop with Ctrl+C
echo.

cd /d "%HERE%"
call npm run dev -- --host

endlocal
