# تست پیش از انتشار استودیو فونت

```bash
# یک‌بار:
npm i -D playwright && npx playwright install chromium
pip install fonttools

# قبل از هر انتشار (پوشهٔ createfonts شامل font-studio.zip و fontstudio.meta.json):
python tools/fontstudio-test/preflight.py path/to/createfonts --previous-version 7
```
- `policy.json`: سقف `minAppVersionCode` و `hostApi`. تا این‌ها را بالا نبرید، استودیوی جدید روی اپ‌های قدیمی هم نصب می‌شود.
- شیم، CSP و فهرست قابلیت‌ها مستقیم از سورس Kotlin اپ خوانده می‌شود؛ پس تست همیشه با اپ فعلی هم‌خوان است.
- تست شامل «اپ جدید»، «اپ قدیمی بدون capabilities()» و «اپ محدود» است.
