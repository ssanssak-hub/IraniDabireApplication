#!/usr/bin/env bash
# libtinytranslate.a (Rust، Apache-2.0) را برای arm64-v8a می‌سازد و در app/src/main/cpp/tinytranslate/ می‌گذارد.
# نیاز: rustup/cargo و NDK. اگر شکست بخورد برنامه بدون tinytranslate ساخته می‌شود.
set -euo pipefail
# نسخه ثابت است تا تغییر API یا قالب بسته‌ها در بالادست بی‌خبر برنامه را خراب نکند
REF="${TINYTRANSLATE_REF:-7a5531ca12c0712394664dd7dc9f94d888c9a6c5}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$HERE/app/src/main/cpp/tinytranslate"
WORK="$(mktemp -d)"
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  export ANDROID_NDK_HOME="$(ls -d "${ANDROID_HOME:?}"/ndk/* | sort | tail -n1)"
fi
rustup target add aarch64-linux-android
command -v cargo-ndk >/dev/null 2>&1 || cargo install cargo-ndk --locked
git init -q "$WORK/tt"
# مدل‌های مخزن بیش از ۱ گیگابایت‌اند؛ فقط کد دریافت می‌شود
git -C "$WORK/tt" remote add origin https://github.com/dkaraush/tinytranslate.git
git -C "$WORK/tt" sparse-checkout set --no-cone '/*' '!/models/'
git -C "$WORK/tt" fetch -q --depth 1 --filter=blob:none origin "$REF"
git -C "$WORK/tt" checkout -q FETCH_HEAD
cd "$WORK/tt"
# panic=unwind تا خطای داخلی موتور به‌جای بستن برنامه، به‌صورت null برگردد
CARGO_PROFILE_RELEASE_PANIC=unwind cargo ndk -t arm64-v8a build --release --features c-api
mkdir -p "$DEST/lib/arm64-v8a" "$DEST/include"
cp target/aarch64-linux-android/release/libtinytranslate.a "$DEST/lib/arm64-v8a/"
cp include/tinytranslate.h "$DEST/include/"
echo "tinytranslate: $(ls -l "$DEST/lib/arm64-v8a/libtinytranslate.a")"
