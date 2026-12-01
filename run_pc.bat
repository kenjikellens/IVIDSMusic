@echo off
setlocal
cd /d "%~dp0"

if /i "%~1"=="--dev" goto :run_gradle

if exist "IVIDSMusic.exe" (
    start "" "IVIDSMusic.exe"
    exit /b 0
)

:run_gradle
echo Launching IVIDS Music Desktop via Gradle...
call gradlew.bat :composeApp:run --no-daemon
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERROR] Failed to launch IVIDS Music Desktop (exit code %ERRORLEVEL%).
    pause
    exit /b %ERRORLEVEL%
)
exit /b 0
