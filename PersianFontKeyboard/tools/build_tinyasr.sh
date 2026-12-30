#!/usr/bin/env bash
# libtinyasr.a (Rust، GPL-3.0-or-later) را برای arm64-v8a می‌سازد و در app/src/main/cpp/tinyasr/lib/ می‌گذارد.
# نیاز: rustup/cargo و NDK (ANDROID_NDK_HOME یا ANDROID_HOME/ndk/<نسخه>). اگر شکست بخورد برنامه بدون tinyasr ساخته می‌شود.
set -euo pipefail
# نسخه ثابت است تا تغییر API بالادست بی‌خبر برنامه را خراب نکند
REF="${TINYASR_REF:-27a9038d667b49350b529dfcadb45c210f98be75}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
# موتور ترجمهٔ tinytranslate هم از همین مرحلهٔ CI ساخته می‌شود (نیازی به تغییر workflow نیست)
bash "$HERE/tools/build_tinytranslate.sh" || echo "::warning::tinytranslate build failed; the app is built without it"
OUT="$HERE/app/src/main/cpp/tinyasr/lib/arm64-v8a"
WORK="$(mktemp -d)"
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  export ANDROID_NDK_HOME="$(ls -d "${ANDROID_HOME:?}"/ndk/* | sort | tail -n1)"
fi
rustup target add aarch64-linux-android
cargo install cargo-ndk --locked
git init -q "$WORK/tinyasr"
git -C "$WORK/tinyasr" fetch -q --depth 1 https://github.com/dkaraush/tinyasr.git "$REF"
git -C "$WORK/tinyasr" checkout -q FETCH_HEAD
cd "$WORK/tinyasr"
cargo ndk -t arm64-v8a build --release --features c-api
mkdir -p "$OUT"
cp target/aarch64-linux-android/release/libtinyasr.a "$OUT/libtinyasr.a"
echo "tinyasr: $(ls -l "$OUT/libtinyasr.a")"
