#!/usr/bin/env bash
# Compila el núcleo nativo Rust (libnextscan_core.so) para Android de forma reproducible.
# Uso: ./scripts/build_rust_android.sh [--include-x86_64]

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust/nextscan-core"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs"
EXPECTED_NDK_VERSION="27.2.12479018"

INCLUDE_X86_64=0
if [[ "${1:-}" == "--include-x86_64" ]]; then
  INCLUDE_X86_64=1
fi

if ! command -v cargo >/dev/null 2>&1; then
  echo "Error: no se encontró 'cargo'. Instala Rust estable antes de continuar." >&2
  exit 1
fi

if ! command -v cargo-ndk >/dev/null 2>&1; then
  echo "Error: no se encontró 'cargo-ndk'. Instálalo con: cargo install cargo-ndk --version 4.1.2" >&2
  exit 1
fi

# Verificar versión recomendada de Android NDK (r27 LTS)
NDK_PATH="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "$NDK_PATH" && -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME/ndk/$EXPECTED_NDK_VERSION" ]]; then
  NDK_PATH="$ANDROID_HOME/ndk/$EXPECTED_NDK_VERSION"
  export ANDROID_NDK_HOME="$NDK_PATH"
fi

if [[ -n "$NDK_PATH" && "$NDK_PATH" != *"$EXPECTED_NDK_VERSION"* ]]; then
  echo "Aviso: se recomienda Android NDK r27 LTS ($EXPECTED_NDK_VERSION). Actual: $NDK_PATH" >&2
fi

TARGETS=(-t arm64-v8a -t armeabi-v7a)
if [[ "$INCLUDE_X86_64" -eq 1 ]]; then
  TARGETS+=(-t x86_64)
fi

mkdir -p "$OUT_DIR"
cd "$RUST_DIR"

echo "Compilando nextscan-core en modo release para: ${TARGETS[*]}"
cargo ndk "${TARGETS[@]}" -o "$OUT_DIR" build --release

echo "Compilación finalizada. Binarios generados en: $OUT_DIR"
find "$OUT_DIR" -name "libnextscan_core.so" -exec ls -lh {} \;
