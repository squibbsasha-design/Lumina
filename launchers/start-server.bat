@echo off
setlocal EnableExtensions EnableDelayedExpansion
rem Lumina / LunaGC 7.0 server launcher - works on any PC.
rem Put this file next to the LunaGC_7.0.0-latest folder. Leave the window open while you play.
rem   start-server.bat --check   only checks Java / MongoDB / ports, does not start the server
title LunaGC 7.0 Server (Lumina)
cd /d "%~dp0"
set "SERVER_DIR=%~dp0LunaGC_7.0.0-latest"
set "JAR=LunaGC-7.0.0.jar"

echo.
echo === Lumina 7.0 server ===

rem ---------------------------------------------------------------- server files
if not exist "%SERVER_DIR%\%JAR%" (
    echo [X] Cannot find "%SERVER_DIR%\%JAR%".
    echo     Put start-server.bat next to the LunaGC_7.0.0-latest folder from the pack.
    goto :fail
)

rem ---------------------------------------------------------------- Java 17+
where java >nul 2>&1
if errorlevel 1 (
    echo [X] Java is not installed or not on PATH.
    echo     Install Java 17 or newer, e.g. https://adoptium.net  ^(Temurin 21^), then run this again.
    goto :fail
)
set "JAVA_VER="
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version"') do if not defined JAVA_VER set "JAVA_VER=%%~v"
set "JAVA_MAJOR=0"
for /f "tokens=1 delims=." %%m in ("!JAVA_VER!") do set "JAVA_MAJOR=%%m"
if !JAVA_MAJOR! LSS 17 (
    echo [X] Java !JAVA_VER! is too old - Java 17 or newer is needed ^(https://adoptium.net^).
    goto :fail
)
echo [OK] Java !JAVA_VER!

rem ---------------------------------------------------------------- MongoDB
netstat -ano | findstr /r /c:":27017 .*LISTENING" >nul 2>&1
if not errorlevel 1 (
    echo [OK] MongoDB is already running
    goto :mongo_ok
)
rem Installed as a Windows service (the normal MongoDB installer does this)?
sc query MongoDB >nul 2>&1
if not errorlevel 1 (
    echo [..] Starting the MongoDB service...
    net start MongoDB >nul 2>&1
    if errorlevel 1 (
        echo [!] Could not start the MongoDB service. Right-click start-server.bat and choose
        echo     "Run as administrator", or start "MongoDB Server" in services.msc.
    )
    goto :mongo_wait
)
rem Find mongod.exe: PATH, the installer's folder, or a portable copy in %USERPROFILE%\mongodb
set "MONGOD="
for /f "delims=" %%m in ('where mongod 2^>nul') do if not defined MONGOD set "MONGOD=%%m"
if not defined MONGOD for /d %%d in ("%ProgramFiles%\MongoDB\Server\*") do if exist "%%d\bin\mongod.exe" set "MONGOD=%%d\bin\mongod.exe"
if not defined MONGOD for /d %%d in ("%USERPROFILE%\mongodb\mongodb-win32-*") do if exist "%%d\bin\mongod.exe" set "MONGOD=%%d\bin\mongod.exe"
if not defined MONGOD (
    echo [X] MongoDB is not installed.
    echo     Install "MongoDB Community Server" ^(7.0^) from https://www.mongodb.com/try/download/community
    echo     and keep "Install MongoD as a Service" ticked, then run this again.
    goto :fail
)
rem Reuse an existing database next to a portable MongoDB (keeps existing accounts); otherwise make one here.
set "MONGO_DATA=%~dp0mongodb-data"
if exist "%USERPROFILE%\mongodb\data\db" if /i not "!MONGOD:%USERPROFILE%\mongodb\=!"=="!MONGOD!" set "MONGO_DATA=%USERPROFILE%\mongodb\data\db"
if not exist "!MONGO_DATA!" mkdir "!MONGO_DATA!"
echo [..] Starting MongoDB from "!MONGOD!"
echo      database folder: "!MONGO_DATA!"
start "MongoDB" /min "!MONGOD!" --dbpath "!MONGO_DATA!" --logpath "!MONGO_DATA!\..\mongod-lumina.log" --bind_ip 127.0.0.1
:mongo_wait
set /a tries=0
:mongo_loop
netstat -ano | findstr /r /c:":27017 .*LISTENING" >nul 2>&1
if not errorlevel 1 goto :mongo_ok
set /a tries+=1
if !tries! gtr 20 (
    echo [X] MongoDB did not start within 20 seconds.
    if defined MONGO_DATA echo     See "!MONGO_DATA!\..\mongod-lumina.log" for why.
    goto :fail
)
ping -n 2 127.0.0.1 >nul
goto :mongo_loop
:mongo_ok
echo [OK] MongoDB is running

rem ---------------------------------------------------------------- ports 443 / 22101
rem An older copy of THIS server is closed. Any other program on port 443 is only reported.
powershell -NoProfile -Command "$p = Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object { $_.CommandLine -match 'LunaGC-7\.0\.0\.jar' }; foreach ($x in $p) { Write-Host ('[..] Closing an old Lumina server (PID ' + $x.ProcessId + ')'); Stop-Process -Id $x.ProcessId -Force }; if ($p) { Start-Sleep 3 }"
set "BLOCKER="
for /f "tokens=5" %%a in ('netstat -ano ^| findstr /r /c:"0.0.0.0:443 .*LISTENING"') do if not defined BLOCKER set "BLOCKER=%%a"
if defined BLOCKER (
    set "BLOCKER_NAME=a program"
    for /f "tokens=1 delims=," %%n in ('tasklist /fo csv /nh /fi "pid eq !BLOCKER!"') do set "BLOCKER_NAME=%%~n"
    echo [X] Port 443 is already used by !BLOCKER_NAME! ^(PID !BLOCKER!^).
    echo     The server needs port 443. Close that program ^(often IIS, VMware, Skype, a VPN or
    echo     another private server^) and run this again.
    goto :fail
)
echo [OK] Ports are free

if /i "%~1"=="--check" (
    echo.
    echo Everything needed is in place. Run start-server.bat without --check to start the server.
    pause
    exit /b 0
)

rem ---------------------------------------------------------------- start
echo.
echo Starting the server. The first start loads resources for a few minutes - wait for "Done!".
cd /d "%SERVER_DIR%"
java -cp "keyoverride;%JAR%" emu.grasscutter.Grasscutter
echo.
echo Server stopped.
pause
exit /b 0

:fail
echo.
echo The server was NOT started. Fix the item marked [X] above and run this file again.
pause
exit /b 1
