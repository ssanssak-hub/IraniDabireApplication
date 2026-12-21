#!/usr/bin/env bash
# آزمون خودکار tinyasr. اگر sample.wav (صدای ذخیره‌شده از عیب‌یابی) کنار این فایل باشد همان آزموده می‌شود.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
W="$(mktemp -d)"
git clone -q --depth 1 --filter=blob:none --sparse https://github.com/dkaraush/tinyasr.git "$W/t"
git -C "$W/t" fetch -q --depth 1 origin 27a9038d667b49350b529dfcadb45c210f98be75
git -C "$W/t" checkout -q 27a9038d667b49350b529dfcadb45c210f98be75
(cd "$W/t" && git sparse-checkout set --no-cone "/*" "!/models/*" /models/en-fa.tzf.gz /models/silero_vad.onnx.gz)
(cd "$W/t" && cargo build --release --features c-api)
gunzip -c "$W/t/models/en-fa.tzf.gz" > "$W/model.tzf"
gunzip -c "$W/t/models/silero_vad.onnx.gz" > "$W/vad.onnx"
if [ -f "$HERE/sample.wav" ]; then IN="$HERE/sample.wav"; else
  IN="$W/en.wav"; espeak-ng -v en-us -s 140 -w "$IN" "Today the weather is sunny and I am reading a book."
fi
ffmpeg -loglevel error -i "$IN" -f s16le -ac 1 -ar 16000 "$W/s.pcm"
cc -O2 -I"$W/t/include" "$HERE/test.c" "$W/t/target/release/libtinyasr.a" -lpthread -ldl -lm -o "$W/test"
"$W/test" "$W/model.tzf" "$W/vad.onnx" "$W/s.pcm"
