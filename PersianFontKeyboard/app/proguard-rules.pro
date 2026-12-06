# فشرده‌سازی کتابخانه‌ها در بیلد release، بدون تغییر رفتار برنامه.
# R8 کد مردهٔ وابستگی‌ها را حذف می‌کند. نام‌ها عوض نمی‌شوند تا بازتاب، Gson،
# JNI و کتابخانه‌هایی که قانون مصرف‌کننده ندارند نشکنند.
# (ابهام‌زدایی حجم dex را خیلی کم می‌کند و ریسک کرش را بالا می‌برد؛ عمداً خاموش است.)
-dontobfuscate

-keepattributes Signature,InnerClasses,EnclosingMethod,Exceptions,*Annotation*,SourceFile,LineNumberTable

# کل کد خودِ برنامه (اکتیویتی، مدل‌های Gson، پل JNI، JavascriptInterface، Room، Hilt تولیدشده)
# دست‌نخورده می‌ماند. فقط کدِ نرسیدنیِ کتابخانه‌ها حذف می‌شود.
-keep class com.example.persianfontkeyboard.** { *; }

# متدهای native باید همان نام را داشته باشند (Whisper، TinyASR، OpenXR، FFmpeg، Vosk، JNA)
-keepclasseswithmembernames class * {
    native <methods>;
}

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ثابت‌های enum (تنظیمات ذخیره‌شده با نام enum) حذف نشوند
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}

# Piper / sherpa-onnx فقط با Class.forName صدا زده می‌شود (اگر aar در libs باشد)
-keep class com.k2fsa.sherpa.onnx.** { *; }

# S Pen Remote سامسونگ فقط با بازتاب و Proxy صدا زده می‌شود
-keep class com.samsung.android.sdk.penremote.** { *; }

# Vosk و JNA نام متد اینترفیس‌ها را در زمان اجرا می‌خوانند
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep class * implements com.sun.jna.Library { *; }
-dontwarn java.awt.**
-dontwarn java.awt.image.**
-dontwarn javax.imageio.**

# پل جاوای FFmpegKit کوچک است؛ بخش سنگین کتابخانه فایل .so است و R8 آن را کوچک نمی‌کند
-keep class com.arthenica.ffmpegkit.** { *; }
-keep class com.arthenica.smartexception.** { *; }
-dontwarn com.arthenica.**

# PdfBox کلاس فیلتر/فونت/رمز را پویا لود می‌کند؛ کوچک‌کردنش PDF را می‌شکند
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-dontwarn javax.xml.stream.**
-dontwarn org.apache.harmony.**
-dontwarn com.google.j2objc.annotations.**

# بارگذار OpenXR
-keep class org.khronos.openxr.** { *; }

# ارجاع‌های اختیاری که روی اندروید کلاس ندارند (بیلد را نشکنند؛ کد واقعی حذف نمی‌شود)
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
-dontwarn aQute.bnd.annotation.**
-dontwarn org.apache.commons.logging.**
