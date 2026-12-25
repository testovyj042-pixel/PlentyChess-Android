#!/usr/bin/env bash
# Fetches PlentyChess source (tag b-v8.0.0 by default) and cross-compiles the
# native UCI binary for Android arm64 using the Android NDK, exactly the way
# upstream's own CI does it (see .github/workflows/plenty.yml in the
# PlentyChess repo: `make arch=android`).
#
# Requires: git, curl, make, and the Android NDK (set ANDROID_NDK_HOME or pass
# --ndk <path>). On Linux/macOS the NDK ships inside Android Studio's SDK at
# $ANDROID_SDK_ROOT/ndk/<version>.
#
# Usage:
#   ./scripts/build_engine.sh [--tag b-v8.0.0] [--ndk /path/to/ndk]
#
# Output:
#   engine-build/arm64-v8a/libplentychess.so
#
set -euo pipefail

TAG="b-v8.0.0"
NDK_HOME="${ANDROID_NDK_HOME:-}"
REPO_URL="https://github.com/Yoshie2000/PlentyChess.git"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --tag) TAG="$2"; shift 2 ;;
    --ndk) NDK_HOME="$2"; shift 2 ;;
    *) echo "Unknown arg: $1"; exit 1 ;;
  esac
done

if [[ -z "$NDK_HOME" ]]; then
  echo "ERROR: Android NDK not found. Set ANDROID_NDK_HOME or pass --ndk <path>." >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SRC_DIR="$ROOT_DIR/engine-src"
OUT_DIR="$ROOT_DIR/engine-build/arm64-v8a"

echo "==> Fetching PlentyChess $TAG"
rm -rf "$SRC_DIR"
git clone --depth 1 --branch "$TAG" "$REPO_URL" "$SRC_DIR"

NDK_BIN="$NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
if [[ ! -d "$NDK_BIN" ]]; then
  # macOS / other host toolchain layout
  NDK_BIN="$(find "$NDK_HOME/toolchains/llvm/prebuilt" -maxdepth 1 -mindepth 1 -type d | head -n1)/bin"
fi
echo "==> Using NDK toolchain: $NDK_BIN"
export PATH="$NDK_BIN:$PATH"

echo "==> Building (make arch=android) — this also downloads the NNUE network via network.txt"
pushd "$SRC_DIR" >/dev/null
make -j"$(nproc 2>/dev/null || sysctl -n hw.ncpu)" EXE=libplentychess.so arch=android
popd >/dev/null

mkdir -p "$OUT_DIR"
cp "$SRC_DIR/libplentychess.so" "$OUT_DIR/libplentychess.so"
echo "==> Done: $OUT_DIR/libplentychess.so"
echo "Run a Gradle build now (or ./gradlew assembleDebug) — copyEngineBinaries will pick this up automatically."
