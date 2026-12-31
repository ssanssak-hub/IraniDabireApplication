# رابط: همهٔ آزمایشگاه‌های «مرکز ابزارها» باید بدون خطای JavaScript باز شوند
import os, re, sys
from _browser import studio, b64, FONT, WEB

with open(os.path.join(WEB, 'js', 'hub.js'), encoding='utf-8') as f:
    block = f.read().split('var SHORT = [', 1)[1].split('\n];', 1)[0]
ids = re.findall(r"^\s*\['(\w+)',", block, re.M)
bad = 0
# بعضی آزمایشگاه‌ها پنجرهٔ خودشان را می‌سازند؛ پس کل صفحه مقایسه می‌شود
STATE = "() => document.body.innerHTML"
data = b64(FONT)
with studio() as (page, errors):
    for i in ids:
        page.reload()  # هر ابزار از صفحهٔ تمیز
        page.wait_for_function('window.StudioDebug')
        page.evaluate("async b => { await StudioDebug.openBytes(Uint8Array.from(atob(b), c => c.charCodeAt(0)), 'test.ttf'); }", data)
        page.wait_for_timeout(400)
        page.evaluate("() => { StudioApp.closeModal(); StudioDebug.go('tools'); }")
        page.wait_for_timeout(300)
        before, seen = page.evaluate(STATE), len(errors)
        found = page.evaluate("i => { const b = document.getElementById(i) || document.querySelector('[data-id=\"' + i + '\"]'); if (!b) return false; b.click(); return true; }", i)
        page.wait_for_timeout(300)
        after = page.evaluate(STATE)
        why = 'دکمه پیدا نشد' if not found else errors[seen] if len(errors) > seen else 'چیزی باز نشد' if before == after else ''
        bad += bool(why)
        print('FAIL' if why else 'OK', i, why)
print('%d ابزار، %d شکست' % (len(ids), bad))
sys.exit(1 if bad or errors or len(ids) < 30 else 0)
