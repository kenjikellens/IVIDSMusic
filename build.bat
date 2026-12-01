@echo off
setlocal enabledelayedexpansion

echo ============================================================
echo   IVIDS Music - Native Multiplatform Build Script
echo ============================================================

echo [1/4] Updating versionCode in composeApp\build.gradle.kts...
powershell -NoProfile -Command "$p='composeApp\build.gradle.kts'; if (Test-Path $p) { $c = Get-Content $p -Raw; $c = [regex]::Replace($c, 'versionCode\s*=\s*(\d+)', { param($m) 'versionCode = ' + ([int]$m.Groups[1].Value + 1) }); Set-Content $p $c -NoNewline -Encoding UTF8; Write-Host 'OK versionCode updated.' }"

echo.
echo [2/4] Compiling Universal Android Release APK (Mobile + TV)...
call gradlew.bat :composeApp:assembleRelease
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Universal Android APK compilation failed!
    exit /b %ERRORLEVEL%
)
if exist "composeApp\build\outputs\apk\release\composeApp-release.apk" (
    copy /Y "composeApp\build\outputs\apk\release\composeApp-release.apk" "IVIDSMusic.apk" >nul
    echo OK Universal APK compiled and copied to IVIDSMusic.apk!
)

echo.
echo [3/4] Building Standalone Windows Desktop Executable (IVIDSMusic.exe)...
call gradlew.bat :composeApp:createDistributable
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Windows Desktop distributable build failed!
    exit /b %ERRORLEVEL%
)
powershell -NoProfile -ExecutionPolicy Bypass -File ".agents\scripts\package-standalone-exe.ps1"
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Standalone Windows EXE packaging failed!
    exit /b %ERRORLEVEL%
)
echo OK Standalone Desktop executable ready: IVIDSMusic.exe

echo.
echo [4/4] Cleaning temporary build and dist directories...
if exist "dist" rmdir /s /q "dist"
if exist "composeApp\build\compose\binaries" rmdir /s /q "composeApp\build\compose\binaries"
if exist "composeApp\build\outputs\apk" rmdir /s /q "composeApp\build\outputs\apk"
if exist "..\ividsmusic_release_temp" (
    rmdir /s /q "..\ividsmusic_release_temp"
    echo OK Deleted temporary release directory
)

echo.
echo ============================================================
echo   SUCCESS: All native binaries built!
echo   - Android APK (Universal): IVIDSMusic.apk
echo   - Desktop PC (Standalone): IVIDSMusic.exe
echo ============================================================
