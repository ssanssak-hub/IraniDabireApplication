# ورکر کلودفلر برای مایکروسافت ترنسلیتور

این ورکر بین برنامه و Azure Translator قرار می‌گیرد تا **کلید Azure داخل برنامه نماند**.
برنامه همان درخواست استاندارد Azure (`POST /translate?api-version=3.0&from=…&to=…` با بدنهٔ `[{"Text":"…"}]`) را به ورکر می‌فرستد و ورکر آن را با کلید خودش به Azure می‌رساند.

## راه‌اندازی

1. در پورتال Azure یک منبع **Translator** بسازید (سطح رایگان F0 تا ۲ میلیون نویسه در ماه) و «Key» و «Location/Region» را بردارید.
2. در همین پوشه:
   ```bash
   npx wrangler login
   npx wrangler secret put MS_KEY        # کلید Azure
   npx wrangler secret put MS_REGION     # مثلاً westeurope (برای منبع global لازم نیست)
   npx wrangler secret put APP_TOKEN     # یک رمز دلخواه و طولانی (پیشنهادی)
   npx wrangler deploy
   ```
3. نشانی ورکر (مثلاً `https://dabireh-translate.<نام-شما>.workers.dev`) را بردارید.
4. در برنامه: **فرهنگ واژگان ← موتور ترجمه ← مایکروسافت ترنسلیتور**
   - «نشانی ورکر کلودفلر / سرور» = نشانی ورکر
   - «کلید Azure» = همان `APP_TOKEN` (اگر نگذاشتید، خالی بماند)
   - ناحیه را در برنامه خالی بگذارید (ورکر خودش می‌گذارد)
5. دکمهٔ «🧪 آزمایش این موتور» را بزنید.

## بررسی سلامت

`GET https://…workers.dev/` → `{"ok":true,"configured":true}` (به Azure درخواست نمی‌فرستد).

## نکته‌ها

- فقط `https` پذیرفته می‌شود.
- برای جلوگیری از سوءاستفاده، `APP_TOKEN` را حتماً بگذارید و در داشبورد Cloudflare یک Rate Limiting Rule هم روی ورکر بسازید.
- ورکر فقط پارامترهای `api-version`، `from`، `to` و `textType` را به Azure می‌دهد و بدنه را تا ۶۰ هزار نویسه می‌پذیرد.
- اگر بدون ورکر و مستقیم می‌خواهید کار کنید، «نشانی» را خالی بگذارید و کلید و ناحیهٔ Azure را در برنامه بدهید.
