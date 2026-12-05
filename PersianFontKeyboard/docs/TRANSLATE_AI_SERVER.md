# حالت «translate» برای هوش مصنوعی برنامه (موتور ترجمه)

موتور ترجمهٔ فرهنگ واژگان دو راه برای هوش مصنوعی دارد:

1. **هوش مصنوعی شخصی (پیشنهادی، بدون تغییر سرور):** در «فرهنگ واژگان ← موتور ترجمه ← هوش مصنوعی شخصی» نشانی و کلید هر سرویس سازگار با OpenAI را بدهید.
2. **هوش مصنوعی برنامه:** همان نشانی `translate-ai` با توکن ورود Firebase. برای ترجمهٔ عمومی بین همهٔ زبان‌ها، سرور باید حالت زیر را هم بشناسد.
   تا زمانی که سرور این حالت را نشناسد، اپ برای مقصد فارسی از حالت قدیمی `mode = "text"` استفاده می‌کند و برای زبان‌های دیگر خطا می‌دهد.

## درخواست (POST، JSON، هدر `Authorization: Bearer <idToken>`)

| فیلد | توضیح |
|---|---|
| `mode` | `"translate"` |
| `text` | متن (حداکثر حدود ۳٬۵۰۰ نویسه؛ اپ متن بلند را تکه‌تکه می‌فرستد) |
| `from` | کد زبان مبدأ (`fa`، `en`، …) یا `"auto"` |
| `to` | کد زبان مقصد |
| `extra` | دستور اضافهٔ کاربر (اختیاری) |

## پاسخ

```json
{ "translation": "متن ترجمه‌شده" }
```

در خطا: وضعیت غیر ۲۰۰ با `{ "error": "پیام" }`. سرور باید همان بررسی‌های `aiEnabled` و اعتبار توکن را مثل بقیهٔ حالت‌ها انجام دهد.

## نمونهٔ پیاده‌سازی (api/translate-ai.js)

داخل همان تابعی که `mode` را می‌خواند، یک شاخهٔ تازه اضافه کنید. تابع `callModel` را با همان کمک‌کنندهٔ مدل چت خودتان (`_ai.js`) عوض کنید:

```js
if (body.mode === "translate") {
  const text = String(body.text || "").slice(0, 4000);
  if (!text.trim()) return res.status(400).json({ error: "متن خالی است" });
  const from = body.from && body.from !== "auto" ? body.from : "the source language (detect automatically)";
  const system =
    `You are a professional translator. Translate the user's text from ${from} to ${body.to}. ` +
    `Output ONLY the translation. Keep line breaks, numbers and names. ` +
    (body.extra ? `Extra instructions: ${String(body.extra).slice(0, 300)}` : "");
  const out = await callModel({ system, user: text, temperature: 0.2 });
  return res.status(200).json({ translation: String(out).trim() });
}
```

## نکتهٔ شبکه

اندروید ۹ به بعد HTTP ساده را مسدود می‌کند. برای LibreTranslate یا Ollama روی شبکهٔ خانگی از HTTPS (مثلاً با یک reverse proxy) استفاده کنید.

## تصحیح‌های ترجمهٔ مشترک (Firestore)

قابلیت «🤝 پیشنهاد به همه» از مجموعهٔ `transFixes` استفاده می‌کند. قاعده‌های تازه در `firebase/firestore.rules` اضافه شده؛ بعد از جایگزینی فایل، آن را منتشر کنید:

```
firebase deploy --only firestore:rules
```

پیشنهادها با وضعیت `pending` ثبت می‌شوند و ادمین از «موتور ترجمه ← بازبینی تصحیح‌های پیشنهادی کاربران» آنها را تأیید (`approved`) یا رد می‌کند. تصحیح‌های تأییدشده برای همهٔ کاربران پیش از موتورهای دیگر نشان داده می‌شود.
