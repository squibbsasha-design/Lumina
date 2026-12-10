@echo off
setlocal EnableExtensions
rem One-click launcher for streaming with Sunshine/Moonlight.
rem Starts the LunaGC server if it isn't up yet, waits for it, launches the
rem game, then stays open until the game closes so the stream ends with it.
cd /d "%~dp0"

call :serverup
if not errorlevel 1 goto launch

echo Starting LunaGC server...
start "LunaGC 7.0 Server (latest)" /min cmd /c "%~dp0start-server.bat"
set /a tries=0
:wait
set /a tries+=1
if %tries% gtr 120 ( echo Server did not start within 2 minutes. & pause & exit /b 1 )
timeout /t 1 /nobreak >nul
call :serverup
if errorlevel 1 goto wait

:launch
call "%~dp0launch-game.bat"
if errorlevel 1 exit /b 1

rem Give the game time to appear, then wait for it to exit.
timeout /t 15 /nobreak >nul
:running
tasklist /FI "IMAGENAME eq GenshinImpact.exe" 2>nul | find /I "GenshinImpact.exe" >nul
if not errorlevel 1 ( timeout /t 5 /nobreak >nul & goto running )
exit /b 0

:serverup
powershell -NoProfile -Command "try { $c = New-Object Net.Sockets.TcpClient; $c.Connect('127.0.0.1',443); $c.Close(); exit 0 } catch { exit 1 }" >nul 2>&1
exit /b %errorlevel%
