# quota-board one-shot build script (machine toolchain pinned). ASCII only:
# PowerShell 5.1 may read this file in the ANSI/GBK code page, so any non-ASCII
# byte in comments can corrupt parsing (seen as skipped env assignments).
# Usage: .\build.ps1                # default assembleRelease
#        .\build.ps1 assembleDebug
#        .\build.ps1 lintDebug
param(
    [string]$Task = "assembleRelease"
)
$ErrorActionPreference = 'Stop'

# AGP JdkImageTransform needs jlink; JBR has none. Pin JDK17 directly, never probe,
# never fall back silently (a bad probe once selected JBR and broke the build).
$env:JAVA_HOME = Join-Path $PSScriptRoot '.tmp-jdk\jdk-17.0.21.1+2'
Write-Output ("[build] JAVA_HOME=" + $env:JAVA_HOME)
$env:ANDROID_HOME = 'D:\rea\tools\android-sdk'
$env:ANDROID_SDK_ROOT = 'D:\rea\tools\android-sdk'
# Keep Gradle / Android writable caches inside the repo (gitignored).
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.gradle-home'
$env:ANDROID_USER_HOME = Join-Path $PSScriptRoot '.android-user'
# Redirect all temp writes (KSP/kotlin-compiler .alive markers) into the repo:
# the sandbox denies writes to the user-profile temp dir.
$repoTmp = Join-Path $PSScriptRoot '.tmp'
New-Item -ItemType Directory -Force -Path $repoTmp | Out-Null
$env:TMP = $repoTmp
$env:TEMP = $repoTmp
$env:TMPDIR = $repoTmp

Set-Location $PSScriptRoot
# Double pin: also pass the build JVM explicitly (forward slashes) so the daemon
# cannot resolve to the jlink-less JBR.
$jdkArg = '-Dorg.gradle.java.home=' + ($env:JAVA_HOME -replace '\\', '/')
& 'D:\rea\tools\gradle-8.10.2\bin\gradle.bat' --no-daemon $jdkArg $Task
exit $LASTEXITCODE
