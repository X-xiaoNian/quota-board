# quota-board 一键构建脚本（固化本机工具链环境变量）
# 用法：.\build.ps1                    # 默认 assembleRelease
#       .\build.ps1 assembleDebug
#       .\build.ps1 lintDebug
param(
    [string]$Task = "assembleRelease"
)
$ErrorActionPreference = 'Stop'

# AGP 的 JdkImageTransform 需要 jlink；JBR 无 jlink，用本地下载的 JDK 17（.tmp-jdk，见 .gitignore）
$env:JAVA_HOME = Join-Path $PSScriptRoot '.tmp-jdk\jdk-17.0.21.1+2'
if (-not (Test-Path (Join-Path $env:JAVA_HOME 'bin\jlink.exe'))) { $env:JAVA_HOME = 'D:\IntelliJ IDEA 2025.1.1.1\jbr' }
$env:ANDROID_HOME = 'D:\rea\tools\android-sdk'
$env:ANDROID_SDK_ROOT = 'D:\rea\tools\android-sdk'
# Gradle / Android 可写缓存收进仓库内（已 gitignore），适配沙箱与换机
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.gradle-home'
$env:ANDROID_USER_HOME = Join-Path $PSScriptRoot '.android-user'

Set-Location $PSScriptRoot
& 'D:\rea\tools\gradle-8.10.2\bin\gradle.bat' --no-daemon $Task
exit $LASTEXITCODE
