#!/bin/sh
# زیر نظر گرفتن پوشهٔ آیکون‌ها: هر PNG که بگذارید چند ثانیه بعد بدون افت کیفیت کم‌حجم و جایگزین اصل می‌شود.
cd "$(dirname "$0")/.." || exit 1
exec java tools/IconOptimizer.java app/app_icons --watch --state tools/.icon-optimizer-state
