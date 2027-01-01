# Ejecutor local y 100 % gratuito de pruebas E2E Smoke de NextScan en Windows (PowerShell).
# Requiere un teléfono Android conectado por USB (Depuración USB activa) o emulador local + Maestro CLI.

$ErrorActionPreference = "Stop"

Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " NextScan - Pruebas Automaticas en Telefono Real (Gratis)   " -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
  Write-Host "[ERROR] No se encontro 'adb'. Instala Android Platform Tools en tu equipo." -ForegroundColor Red
  exit 1
}

if (-not (Get-Command maestro -ErrorAction SilentlyContinue)) {
  Write-Host "[ERROR] No se encontro 'maestro'. Instalalo gratis desde https://maestro.mobile.dev" -ForegroundColor Red
  exit 1
}

$devices = adb devices | Select-String -Pattern "\tdevice$"
if (-not $devices) {
  Write-Host "[ERROR] No hay ningun telefono Android conectado y autorizado por USB." -ForegroundColor Red
  Write-Host "Conecta tu telefono con Depuracion USB activada y vuelve a intentarlo." -ForegroundColor Yellow
  exit 1
}

Write-Host "[1/3] Compilando e instalando la version de prueba en tu telefono..." -ForegroundColor Yellow
& .\gradlew.bat :app:installDebug --console=plain
if ($LASTEXITCODE -ne 0) {
  Write-Host "[ERROR] Fallo la compilacion o instalacion en el telefono." -ForegroundColor Red
  exit 1
}

Write-Host "[2/3] Limpiando registro previo y ejecutando pruebas visuales Maestro..." -ForegroundColor Yellow
adb logcat -c
maestro test .maestro/
$maestroExit = $LASTEXITCODE

Write-Host "[3/3] Revisando alertas de salud de Android (StrictMode)..." -ForegroundColor Yellow
$strictHits = adb logcat -d | Select-String -Pattern "StrictMode"
if ($strictHits) {
  Write-Host "[AVISO] Se detectaron avisos de StrictMode durante la prueba:" -ForegroundColor Yellow
  $strictHits | Select-Object -First 15 | ForEach-Object { Write-Host "  $_" }
} else {
  Write-Host "[OK] Cero alertas de salud (StrictMode limpio)." -ForegroundColor Green
}

if ($maestroExit -ne 0) {
  Write-Host "[FALLO] Alguna pantalla no respondio como se esperaba. Revisa el reporte anterior." -ForegroundColor Red
  exit $maestroExit
}

Write-Host "[EXITO] Todas las pruebas automaticas en telefono pasaron correctamente." -ForegroundColor Green
