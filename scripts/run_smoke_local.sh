#!/usr/bin/env bash
# Ejecutor local y 100 % gratuito de pruebas E2E Smoke de NextScan en Linux y macOS.
# Requiere un teléfono Android conectado por USB (Depuración USB activa) o emulador local + Maestro CLI.

set -euo pipefail

echo "============================================================"
echo " NextScan - Pruebas Automáticas en Teléfono Real (Gratis)   "
echo "============================================================"

if ! command -v adb >/dev/null 2>&1; then
  echo "[ERROR] No se encontró 'adb'. Instala Android Platform Tools en tu equipo."
  exit 1
fi

if ! command -v maestro >/dev/null 2>&1; then
  echo "[ERROR] No se encontró 'maestro'. Instálalo gratis desde https://maestro.mobile.dev"
  exit 1
fi

if ! adb devices | grep -qE '[[:space:]]device$'; then
  echo "[ERROR] No hay ningún teléfono Android conectado y autorizado por USB."
  echo "Conecta tu teléfono con Depuración USB activada y vuelve a intentarlo."
  exit 1
fi

echo "[1/3] Compilando e instalando la versión de prueba en tu teléfono..."
./gradlew :app:installDebug --console=plain

echo "[2/3] Limpiando registro previo y ejecutando pruebas visuales Maestro..."
adb logcat -c
set +e
maestro test .maestro/
MAESTRO_EXIT=$?
set -e

echo "[3/3] Revisando alertas de salud de Android (StrictMode)..."
if adb logcat -d | grep -q "StrictMode"; then
  echo "[AVISO] Se detectaron avisos de StrictMode durante la prueba:"
  adb logcat -d | grep "StrictMode" | head -n 15
else
  echo "[OK] Cero alertas de salud (StrictMode limpio)."
fi

if [ "$MAESTRO_EXIT" -ne 0 ]; then
  echo "[FALLO] Alguna pantalla no respondió como se esperaba. Revisa el reporte anterior."
  exit "$MAESTRO_EXIT"
fi

echo "[EXITO] Todas las pruebas automáticas en teléfono pasaron correctamente."
