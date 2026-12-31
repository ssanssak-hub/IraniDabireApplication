#!/bin/bash
# تست استودیو؛ فقط شکستِ «تازه» (خارج از known-failures.txt) اجرا را متوقف می‌کند
cd "$(dirname "$0")/../.." || exit 2
log=$(mktemp)
bash createfonts/run_all.sh 2>&1 | tee "$log"
line=$(grep '^نتیجه:' "$log") || { echo "تست‌ها کامل اجرا نشدند"; exit 1; }
new=0
for f in $(grep '^شکست‌ها:' "$log" | cut -d: -f2); do
  grep -qx "$f" tools/fontstudio/known-failures.txt || { echo "::error::شکست تازه: $f"; new=1; }
done
echo "$line"
exit $new
