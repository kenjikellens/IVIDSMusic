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
echo [3/4] Building Windows Desktop App Image and Installer (.exe)...
call gradlew.bat :composeApp:createDistributable
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Windows Desktop distributable build failed!
    exit /b %ERRORLEVEL%
)
if exist "composeApp\build\compose\binaries\main\app\IVIDS Music\IVIDS Music.exe" (
    if exist "dist\IVIDSMusic_PC" rmdir /s /q "dist\IVIDSMusic_PC"
    mkdir "dist\IVIDSMusic_PC" >nul 2>nul
    xcopy /E /I /Y /Q "composeApp\build\compose\binaries\main\app\IVIDS Music\*" "dist\IVIDSMusic_PC\" >nul
    echo OK Standalone Desktop app ready: dist\IVIDSMusic_PC\IVIDS Music.exe
)

call gradlew.bat :composeApp:packageExe
if %ERRORLEVEL% EQU 0 (
    if exist "composeApp\build\compose\binaries\main\exe\*.exe" (
        for %%f in ("composeApp\build\compose\binaries\main\exe\*.exe") do (
            copy /Y "%%f" "IVIDSMusic_PC.exe" >nul
        )
        echo OK Windows installer packaged: IVIDSMusic_PC.exe
    )
) else (
    echo [WARN] Windows installer packaging skipped or failed; standalone app remains ready at dist\IVIDSMusic_PC\IVIDS Music.exe
)

echo.
echo [4/4] Cleaning temporary staging directories...
if exist "..\ividsmusic_release_temp" (
    rmdir /s /q "..\ividsmusic_release_temp"
    echo OK Deleted temporary release directory
)

echo.
echo ============================================================
echo   SUCCESS: All native binaries built!
echo   - Android APK (Universal): IVIDSMusic.apk
echo   - Desktop PC Installer   : IVIDSMusic_PC.exe
echo   - Desktop PC Portable    : dist\IVIDSMusic_PC\IVIDS Music.exe
echo ============================================================
