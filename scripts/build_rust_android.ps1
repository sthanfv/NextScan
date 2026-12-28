<#
.SYNOPSIS
Compila el núcleo nativo Rust (libnextscan_core.so) para Android de forma reproducible en Windows.

.PARAMETER IncludeX86_64
Incluye también la ABI x86_64 (útil para emuladores o Chromebooks).
#>
param(
  [switch]$IncludeX86_64
)

$ErrorActionPreference = "Stop"

$RootDir = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$RustDir = Join-Path $RootDir "rust\nextscan-core"
$OutDir = Join-Path $RootDir "app\src\main\jniLibs"
$ExpectedNdkVersion = "27.2.12479018"

if (-not (Get-Command cargo -ErrorAction SilentlyContinue)) {
  throw "No se encontró 'cargo'. Instala Rust estable antes de continuar."
}
if (-not (Get-Command cargo-ndk -ErrorAction SilentlyContinue)) {
  throw "No se encontró 'cargo-ndk'. Instálalo con: cargo install cargo-ndk --version 4.1.2"
}

$NdkPath = $env:ANDROID_NDK_HOME
if ([string]::IsNullOrWhiteSpace($NdkPath)) { $NdkPath = $env:ANDROID_NDK_ROOT }
if ([string]::IsNullOrWhiteSpace($NdkPath) -and -not [string]::IsNullOrWhiteSpace($env:LOCALAPPDATA)) {
  $Candidate = Join-Path $env:LOCALAPPDATA "Android\Sdk\ndk\$ExpectedNdkVersion"
  if (Test-Path $Candidate) {
    $NdkPath = $Candidate
    $env:ANDROID_NDK_HOME = $Candidate
  }
}

if (-not [string]::IsNullOrWhiteSpace($NdkPath) -and ($NdkPath -notlike "*$ExpectedNdkVersion*")) {
  Write-Warning "Se recomienda Android NDK r27 LTS ($ExpectedNdkVersion). Actual: $NdkPath"
}

$Targets = @("-t", "arm64-v8a", "-t", "armeabi-v7a")
if ($IncludeX86_64) {
  $Targets += @("-t", "x86_64")
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
Push-Location $RustDir
try {
  Write-Host "Compilando nextscan-core en modo release para: $($Targets -join ' ')"
  & cargo ndk @Targets -o $OutDir build --release
  if ($LASTEXITCODE -ne 0) {
    throw "cargo ndk finalizó con código de salida $LASTEXITCODE"
  }
} finally {
  Pop-Location
}

Write-Host "Compilación finalizada. Binarios generados en: $OutDir"
Get-ChildItem -Path $OutDir -Recurse -Filter "libnextscan_core.so" | Format-Table FullName, Length -AutoSize
