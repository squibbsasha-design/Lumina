@echo off
setlocal
rem LunaGC 7.0 (latest resources) server launcher.
rem Run this and leave the window open. It also runs MongoDB if needed.
title LunaGC 7.0 Server (latest)
cd /d "%~dp0"

rem --- ensure MongoDB is running ---
if exist "C:\Users\Angel\mongodb\mongodb-win32-x86_64-windows-7.0.14\bin\mongod.exe" (
    tasklist /FI "IMAGENAME eq mongod.exe" 2>nul | find /I "mongod.exe" >nul
    if errorlevel 1 (
        echo Starting MongoDB...
        start "MongoDB" /min "C:\Users\Angel\mongodb\mongodb-win32-x86_64-windows-7.0.14\bin\mongod.exe" --dbpath "C:\Users\Angel\mongodb\data\db" --logpath "C:\Users\Angel\mongodb\mongod.log" --bind_ip 127.0.0.1
        timeout /t 3 /nobreak >nul
    )
)

echo Starting LunaGC 7.0 server (latest resources)...
echo Clearing any stale LunaGC server on ports 443 / 22101...
wmic process where "name='java.exe' and commandline like '%%LunaGC-7.0.0.jar%%'" call terminate >nul 2>&1
for /f "tokens=5" %%a in ('netstat -ano ^| findstr "LISTENING" ^| findstr "0.0.0.0:443 "') do taskkill /F /PID %%a >nul 2>&1
for /f "tokens=4" %%a in ('netstat -ano ^| findstr ":22101 " ^| findstr "UDP"') do taskkill /F /PID %%a >nul 2>&1

set /a attempts=0
:waitfree
set /a attempts+=1
if %attempts% gtr 20 goto free
netstat -ano | findstr "LISTENING" | findstr "0.0.0.0:443 " >nul 2>&1 && ( timeout /t 1 /nobreak >nul & goto waitfree )
goto free
:free

timeout /t 1 /nobreak >nul
cd /d "%~dp0LunaGC_7.0.0-latest"
java -cp "keyoverride;LunaGC-7.0.0.jar" emu.grasscutter.Grasscutter
echo.
echo Server stopped.
pause
