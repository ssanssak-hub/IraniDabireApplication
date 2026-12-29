# کیبورد و فونت فارسی (Persian Font Keyboard)

اپلیکیشن اندروید برای نوشتن، طراحی متن و کار با خط‌ها و دبیره‌های ایرانی.

## امکانات

- **نوشتن و خط:** کیبورد اپلیکیشن، تبدیل خط، جدول الفبای دبیره‌ها، دست‌خط، دانلود فونت و ساخت و ویرایش فونت
- **فرهنگ واژگان:** دیکشنری شخصی و مشترک، آموزش، کارت مرور، آزمون و بازی
- **ترجمه:** ترجمهٔ متن، فایل، عکس، دوربین (AR) و مکالمه
- **صدا و فیلم:** تبدیل گفتار به متن، تبدیل متن به گفتار، زیرنویس، دوبله و استودیوی صدا
- **تصویر:** ویرایش عکس، طراحی آزاد، استیکر، ایموجی، QR، اسکن سند و خروجی PDF
- **دیگر:** تالار گفتگو (آنلاین و آفلاین)، تالار کتیبه‌ها (VR)، تلویزیون و رادیو، چاپ و قفل برنامه

فهرست صفحه‌ها و دکمه‌ها در [SCREENS.md](SCREENS.md) آمده است.

## ساختار مخزن

| مسیر | محتوا |
|---|---|
| `PersianFontKeyboard/app` | برنامهٔ اندروید |
| `PersianFontKeyboard/music-engine` | ماژول موتور موسیقی |
| `PersianFontKeyboard/tvradio-module` | ماژول دانلودی تلویزیون و رادیو |
| `central-bot` | Worker ربات مرکزی ([راهنما](central-bot/README-fa.md)) |
| `cloudflare-worker` | Worker کلادفلر |
| `.github/workflows` | بیلد، آزمون و انتشار خودکار |

## ساخت برنامه

پیش‌نیازها:

- JDK 17 یا بالاتر
- Gradle 9 (سازگار با Android Gradle Plugin 9.5)
- Android SDK 37.1
- NDK `27.0.12077973` و CMake `3.22.1`

```bash
git clone https://github.com/ssanssak-hub/Persian-font-keyboard.git
cd Persian-font-keyboard/PersianFontKeyboard
gradle assembleDebug
```

حداقل نسخهٔ اندروید: ۷ (API 24). بخشی از امکانات فقط روی دستگاه‌های ۶۴ بیتی یا اندرویدهای جدیدتر کار می‌کند.

## مجوز

کد این پروژه با مجوز [GNU GPL v3.0](LICENSE) منتشر می‌شود.

## کتابخانه‌های شخص ثالث

هر کتابخانه مجوز خودش را دارد. پیش از انتشار به این موارد توجه کنید:

- `youtubedl-android`: مجوز GPL-3.0
- `ffmpeg-kit-full`: مجوز LGPL-3.0
- Samsung S Pen SDK و سرویس‌های Google (ML Kit، Play Services، Firebase): شرایط استفادهٔ اختصاصی
