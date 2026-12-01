<#
.SYNOPSIS
Packages the compiled Compose Desktop distributable into a single standalone runnable IVIDSMusic.exe at workspace root.
#>
param(
    [string]$DistributableDir = "composeApp\build\compose\binaries\main\app\IVIDS Music",
    [string]$OutputExe = "IVIDSMusic.exe",
    [string]$IconPath = "composeApp\src\desktopMain\resources\icon.ico",
    [string]$AppVersion = ""
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$rootDir = Resolve-Path (Join-Path $scriptDir "..\..")

Push-Location $rootDir
try {
    if (-not (Test-Path $DistributableDir)) {
        throw "Distributable folder not found: $DistributableDir"
    }

    if ([string]::IsNullOrWhiteSpace($AppVersion)) {
        $gradleFile = Get-Content "composeApp\build.gradle.kts" -Raw
        $match = [regex]::Match($gradleFile, 'packageVersion\s*=\s*"([^"]+)"')
        if ($match.Success) {
            $AppVersion = $match.Groups[1].Value
        } else {
            $AppVersion = "0.3.0"
        }
    }
    $numericVersion = ($AppVersion -replace '[^0-9.]', '').Trim('.')
    if ([string]::IsNullOrWhiteSpace($numericVersion)) { $numericVersion = "0.3.0" }
    while (($numericVersion.Split('.')).Count -lt 4) { $numericVersion = "$numericVersion.0" }

    $cscPath = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
    if (-not (Test-Path $cscPath)) {
        throw "Windows C# compiler not found at $cscPath"
    }

    $stageDir = Join-Path $env:TEMP ("ivids_exe_stage_" + [guid]::NewGuid().ToString("N"))
    New-Item -ItemType Directory -Force -Path $stageDir | Out-Null

    try {
        $zipPath = Join-Path $stageDir "app.zip"
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        [System.IO.Compression.ZipFile]::CreateFromDirectory(
            (Resolve-Path $DistributableDir).Path,
            $zipPath,
            [System.IO.Compression.CompressionLevel]::Fastest,
            $false
        )

        $hashHex = (Get-FileHash $zipPath -Algorithm SHA256).Hash.Substring(0, 12).ToLowerInvariant()
        $buildId = "$($AppVersion -replace '[^A-Za-z0-9._-]', '')_$hashHex"

        $asmInfoPath = Join-Path $stageDir "AssemblyInfo.cs"
        $asmInfo = @"
using System.Reflection;

[assembly: AssemblyTitle("IVIDS Music")]
[assembly: AssemblyDescription("IVIDS Music — High-Fidelity Native Music Player & Downloader")]
[assembly: AssemblyCompany("KenjiGames")]
[assembly: AssemblyProduct("IVIDS Music")]
[assembly: AssemblyVersion("$numericVersion")]
[assembly: AssemblyFileVersion("$numericVersion")]
[assembly: AssemblyInformationalVersion("$buildId")]
"@
        Set-Content -Path $asmInfoPath -Value $asmInfo -Encoding UTF8

        $launcherCs = Join-Path $scriptDir "StandaloneLauncher.cs"
        $iconArg = if (Test-Path $IconPath) { "/win32icon:`"$((Resolve-Path $IconPath).Path)`"" } else { "" }
        $tempOutExe = Join-Path $stageDir "IVIDSMusic.exe"

        $cscArgs = @(
            "/nologo",
            "/optimize+",
            "/platform:x64",
            "/target:winexe",
            "/out:`"$tempOutExe`"",
            "/r:System.IO.Compression.dll",
            "/r:System.IO.Compression.FileSystem.dll",
            "/r:System.Windows.Forms.dll",
            "/resource:`"$zipPath`",app.zip"
        )
        if ($iconArg) { $cscArgs += $iconArg }
        $cscArgs += "`"$launcherCs`""
        $cscArgs += "`"$asmInfoPath`""

        $proc = Start-Process -FilePath $cscPath -ArgumentList $cscArgs -NoNewWindow -Wait -PassThru
        if ($proc.ExitCode -ne 0 -or -not (Test-Path $tempOutExe)) {
            throw "csc.exe failed compiling standalone executable (exit $($proc.ExitCode))."
        }

        Copy-Item -Force $tempOutExe $OutputExe
        Write-Host "Packaged standalone executable: $OutputExe (build $buildId)"
    } finally {
        Remove-Item -Recurse -Force $stageDir -ErrorAction SilentlyContinue
    }
} finally {
    Pop-Location
}
