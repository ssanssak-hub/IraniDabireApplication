#!/usr/bin/env bash
# آزمایش بسته با کد خود برنامه: باید با کلید درست باز شود و در همهٔ حالت‌های خراب رد شود.
# استفاده: test_package.sh <module.zip>   (متغیرها: TVRADIO_ZIP_KEY و TVRADIO_SIGN_PUBLIC)
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
ZIP=$(realpath "$1")
W=$(mktemp -d)
trap 'rm -rf "$W"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -nowarn -d "$W/bin" \
  "$ROOT/PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/tvradio/TvRadioPackage.java" \
  "$ROOT/tools/tvradio/VerifyPackage.java"
run() { java -cp "$W/bin" VerifyPackage "$@"; }
reject() { if run "$2" "$W/x" ${3:-} >/dev/null 2>&1; then echo "❌ accepted: $1"; exit 1; else echo "✅ rejected: $1"; fi; rm -rf "$W/x"; }

run "$ZIP" "$W/ok" && echo "✅ opened with the right key"
reject "other application" "$ZIP" com.other.app
TVRADIO_ZIP_KEY=$(head -c32 /dev/urandom | base64) reject "wrong password" "$ZIP"
python3 - "$ZIP" "$W" <<'PY'
import sys, zipfile
src, out = sys.argv[1], sys.argv[2]
for name in ("module.json", "payload.enc", "module.sig"):
    with zipfile.ZipFile(src) as a, zipfile.ZipFile(f"{out}/bad-{name}.zip", "w") as b:
        for n in a.namelist():
            data = bytearray(a.read(n))
            if n == name:
                data[len(data) // 2] ^= 1
            b.writestr(n, bytes(data))
PY
for name in module.json payload.enc module.sig; do reject "tampered $name" "$W/bad-$name.zip"; done
head -c 200 "$ZIP" > "$W/short.zip"; reject "incomplete download" "$W/short.zip"
