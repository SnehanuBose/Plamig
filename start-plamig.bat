@echo off
title Plamig Launcher
echo Starting Plamig Backend...

:: Start Backend in a new window
start "Plamig Backend" cmd /k "cd /d "%~dp0backend" && .\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev"

echo Waiting for backend to be ready on port 8080...
:wait_backend
powershell -NoProfile -Command "try { $tcp = New-Object System.Net.Sockets.TcpClient('127.0.0.1', 8080); $tcp.Close(); exit 0 } catch { exit 1 }" >nul 2>&1
if errorlevel 1 (
    timeout /t 2 /nobreak >nul
    goto wait_backend
)

echo Backend is up! Starting Plamig Frontend...
start "Plamig Frontend" cmd /k "cd /d "%~dp0frontend" && npm run dev -- --host 127.0.0.1"

:: Wait briefly for Vite dev server to initialize, then open the app in the default browser
timeout /t 3 /nobreak >nul
start "" "http://127.0.0.1:5173"

echo Plamig is running! You can close this launcher window.
