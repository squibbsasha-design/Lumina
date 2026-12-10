@echo off
setlocal EnableExtensions
rem Launch the game once the server is up (7.0, latest resources).
rem Usage: launch-game.bat [game_dir]
rem Defaults to the 7.0 client in the genshin 7.0 folder.

set "GAME_DIR=%~1"
if "%GAME_DIR%"=="" set "GAME_DIR=%LUMINA_GAME_DIR%"
if "%GAME_DIR%"=="" set "GAME_DIR=%~dp0.."

rem Make sure the server is reachable.
powershell -NoProfile -Command "try { $c = New-Object Net.Sockets.TcpClient; $c.Connect('127.0.0.1',443); $c.Close(); exit 0 } catch { exit 1 }" >nul 2>&1
if errorlevel 1 (
  echo Server is not running. Start it first:  start-server.bat
  pause
  exit /b 1
)

set "EXE=%GAME_DIR%\GenshinImpact.exe"
if not exist "%EXE%" ( echo Game not found: %EXE% & pause & exit /b 1 )

echo Launching %EXE% ...
start "" /D "%GAME_DIR%" "%EXE%"
exit /b 0
