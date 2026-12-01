<#
.SYNOPSIS
Packages the compiled Compose Desktop distributable into a single standalone runnable IVIDSMusic.exe (<100 MB) at workspace root.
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

<#
.SYNOPSIS
Extracts all Material icon internal class prefixes referenced by compiled application JARs outside the extended icon pack.
#>
function Get-ReferencedIconClasses {
    param([string]$AppJarDir)

    Add-Type -AssemblyName System.IO.Compression
    $used = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::Ordinal)
    $pattern = [regex]'androidx/compose/material/icons/(?:[a-z]+/)*[A-Za-z0-9_]+Kt'

    foreach ($jar in (Get-ChildItem $AppJarDir -Filter "*.jar")) {
        if ($jar.Name -like "material-icons-extended*") { continue }
        $fs = [System.IO.File]::OpenRead($jar.FullName)
        try {
            $zip = New-Object System.IO.Compression.ZipArchive($fs, [System.IO.Compression.ZipArchiveMode]::Read)
            try {
                foreach ($entry in $zip.Entries) {
                    if (-not $entry.FullName.EndsWith(".class", [System.StringComparison]::OrdinalIgnoreCase)) { continue }
                    $stream = $entry.Open()
                    $ms = New-Object System.IO.MemoryStream
                    try {
                        $stream.CopyTo($ms)
                        $text = [System.Text.Encoding]::ASCII.GetString($ms.ToArray())
                        foreach ($m in $pattern.Matches($text)) {
                            [void]$used.Add($m.Value)
                        }
                    } finally {
                        $ms.Dispose()
                        $stream.Dispose()
                    }
                }
            } finally {
                $zip.Dispose()
            }
        } finally {
            $fs.Dispose()
        }
    }
    return $used
}

<#
.SYNOPSIS
Rewrites a JAR file keeping only entries matching the supplied KeepPredicate scriptblock.
#>
function Optimize-JarEntries {
    param(
        [string]$JarPath,
        [scriptblock]$KeepPredicate
    )

    Add-Type -AssemblyName System.IO.Compression
    $tempJar = "$JarPath.tmp"
    $inFs = [System.IO.File]::OpenRead($JarPath)
    $outFs = [System.IO.File]::Create($tempJar)
    try {
        $inZip = New-Object System.IO.Compression.ZipArchive($inFs, [System.IO.Compression.ZipArchiveMode]::Read)
        $outZip = New-Object System.IO.Compression.ZipArchive($outFs, [System.IO.Compression.ZipArchiveMode]::Create)
        try {
            foreach ($entry in $inZip.Entries) {
                if (-not (& $KeepPredicate $entry.FullName)) { continue }
                if ([string]::IsNullOrEmpty($entry.Name)) { continue }
                $newEntry = $outZip.CreateEntry($entry.FullName, [System.IO.Compression.CompressionLevel]::Optimal)
                $src = $entry.Open()
                $dst = $newEntry.Open()
                try {
                    $src.CopyTo($dst)
                } finally {
                    $dst.Dispose()
                    $src.Dispose()
                }
            }
        } finally {
            $outZip.Dispose()
            $inZip.Dispose()
        }
    } finally {
        $outFs.Dispose()
        $inFs.Dispose()
    }
    Move-Item -Force $tempJar $JarPath
}

Push-Location $rootDir
try {
    if (-not (Test-Path $DistributableDir)) {
        throw "Distributable folder not found: $DistributableDir"
    }

    if ([string]::IsNullOrWhiteSpace($AppVersion)) {
        $gradleFile = Get-Content "composeApp\build.gradle.kts" -Raw
        $match = [regex]::Match($gradleFile, 'packageVersion\s*=\s*"([^"]+)"')
        $AppVersion = if ($match.Success) { $match.Groups[1].Value } else { "0.3.1" }
    }
    $numericVersion = ($AppVersion -replace '[^0-9.]', '').Trim('.')
    if ([string]::IsNullOrWhiteSpace($numericVersion)) { $numericVersion = "0.3.1" }
    while (($numericVersion.Split('.')).Count -lt 4) { $numericVersion = "$numericVersion.0" }

    $cscPath = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
    if (-not (Test-Path $cscPath)) {
        throw "Windows C# compiler not found at $cscPath"
    }

    $stageDir = Join-Path $env:TEMP ("ivids_exe_stage_" + [guid]::NewGuid().ToString("N"))
    $bundleStageDir = Join-Path $stageDir "bundle"
    New-Item -ItemType Directory -Force -Path $bundleStageDir | Out-Null

    try {
        Copy-Item -Path (Join-Path (Resolve-Path $DistributableDir).Path "*") -Destination $bundleStageDir -Recurse -Force

        $appDir = Join-Path $bundleStageDir "app"
        $cfgPath = Join-Path $appDir "IVIDS Music.cfg"
        $buildEpochMs = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
        if (Test-Path $cfgPath) {
            $cfgLines = Get-Content $cfgPath -Encoding UTF8 | Where-Object { $_ -notmatch '^java-options=-Divids\.build\.epoch=' }
            $updatedCfg = New-Object 'System.Collections.Generic.List[string]'
            $inserted = $false
            foreach ($line in $cfgLines) {
                $updatedCfg.Add($line)
                if (-not $inserted -and $line.Trim() -eq "[JavaOptions]") {
                    $updatedCfg.Add("java-options=-Divids.build.epoch=$buildEpochMs")
                    $inserted = $true
                }
            }
            if (-not $inserted) {
                $updatedCfg.Add("[JavaOptions]")
                $updatedCfg.Add("java-options=-Divids.build.epoch=$buildEpochMs")
            }
            $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
            [System.IO.File]::WriteAllLines($cfgPath, $updatedCfg, $utf8NoBom)
        }

        $usedIcons = Get-ReferencedIconClasses -AppJarDir $appDir
        foreach ($iconsJar in (Get-ChildItem $appDir -Filter "material-icons-extended*.jar")) {
            Optimize-JarEntries -JarPath $iconsJar.FullName -KeepPredicate {
                param($fullName)
                if (-not $fullName.EndsWith(".class", [System.StringComparison]::OrdinalIgnoreCase)) { return $true }
                if (-not $fullName.StartsWith("androidx/compose/material/icons/", [System.StringComparison]::Ordinal)) { return $true }
                $classBase = ($fullName -replace '\$.*\.class$', '' -replace '\.class$', '')
                return $usedIcons.Contains($classBase)
            }
        }

        foreach ($sqliteJar in (Get-ChildItem $appDir -Filter "sqlite-jdbc-*.jar")) {
            Optimize-JarEntries -JarPath $sqliteJar.FullName -KeepPredicate {
                param($fullName)
                if (-not $fullName.StartsWith("org/sqlite/native/", [System.StringComparison]::Ordinal)) { return $true }
                return $fullName.StartsWith("org/sqlite/native/Windows/x86_64/", [System.StringComparison]::OrdinalIgnoreCase)
            }
        }

        $zipPath = Join-Path $stageDir "app.zip"
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        [System.IO.Compression.ZipFile]::CreateFromDirectory(
            $bundleStageDir,
            $zipPath,
            [System.IO.Compression.CompressionLevel]::Optimal,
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
        $sizeMb = [math]::Round((Get-Item $OutputExe).Length / 1MB, 2)
        Write-Host "Packaged standalone executable: $OutputExe ($sizeMb MB, build $buildId)"
    } finally {
        Remove-Item -Recurse -Force $stageDir -ErrorAction SilentlyContinue
    }
} finally {
    Pop-Location
}
