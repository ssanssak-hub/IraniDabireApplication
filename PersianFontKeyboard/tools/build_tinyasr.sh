#!/usr/bin/env bash
# libtinyasr.a (Rust، GPL-3.0-or-later) را برای arm64-v8a می‌سازد و در app/src/main/cpp/tinyasr/lib/ می‌گذارد.
# نیاز: rustup/cargo و NDK (ANDROID_NDK_HOME یا ANDROID_HOME/ndk/<نسخه>). اگر شکست بخورد برنامه بدون tinyasr ساخته می‌شود.
set -euo pipefail
REF="${TINYASR_REF:-main}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$HERE/app/src/main/cpp/tinyasr/lib/arm64-v8a"
WORK="$(mktemp -d)"
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  export ANDROID_NDK_HOME="$(ls -d "${ANDROID_HOME:?}"/ndk/* | sort | tail -n1)"
fi
rustup target add aarch64-linux-android
cargo install cargo-ndk --locked
git clone --depth 1 --branch "$REF" https://github.com/dkaraush/tinyasr.git "$WORK/tinyasr"
cd "$WORK/tinyasr"
cargo ndk -t arm64-v8a build --release --features c-api
mkdir -p "$OUT"
cp target/aarch64-linux-android/release/libtinyasr.a "$OUT/libtinyasr.a"
echo "tinyasr: $(ls -l "$OUT/libtinyasr.a")"
