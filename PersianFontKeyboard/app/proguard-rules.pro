# Add project specific ProGuard rules here.

# Piper روی گوشی: sherpa-onnx با بازتاب صدا زده می‌شود
-keep class com.k2fsa.sherpa.onnx.** { *; }

# ═══════════════════════════════════════════════════════════════════════════
# قوانین R8 — فقط وقتی لازم‌اند که در gradle.properties مقدار shrinkRelease=true باشد
# ═══════════════════════════════════════════════════════════════════════════

# کد خودِ برنامه دست‌نخورده می‌ماند (Gson/Room/Firestore/بازتاب/JNI همه به نام کلاس‌های برنامه وابسته‌اند)
-keep class com.example.persianfontkeyboard.** { *; }
-dontobfuscate

# اطلاعات نوع/حاشیه‌نویسی که Gson، Retrofit، Room و Firestore هنگام اجرا می‌خوانند
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# ffmpeg-kit: کتابخانهٔ بومی کلاس‌های جاوا را با نام صدا می‌زند
-keep class com.arthenica.** { *; }

# Vosk + JNA (JNA با بازتاب و نام ساختار/متد کار می‌کند)
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-dontwarn java.awt.**

# SDK قلم سامسونگ (با Class.forName صدا زده می‌شود)
-keep class com.samsung.** { *; }
# بخشی از کلاس‌های سامسونگ (مثل SemFloatingFeature) فقط روی گوشی‌های سامسونگ وجود دارند و در زمان بیلد پیدا نمی‌شوند
-dontwarn com.samsung.**

# بارگذار OpenXR، PDFBox، SVG، ZXing، Piper
-keep class org.khronos.** { *; }
-keep class com.tom_roush.** { *; }
-keep class com.caverock.androidsvg.** { *; }
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }

# commons-compress: بازکردن بستهٔ مدل‌ها (.tar.bz2/.tar.gz) و بستهٔ پایتونِ yt-dlp؛ فکتوری‌هایش با ServiceLoader/نام کار می‌کنند
-keep class org.apache.commons.compress.** { *; }

# ورود با گوگل: Credential Manager کلاس ارائه‌دهندهٔ Play Services را با نام بارگذاری می‌کند
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# کلاس‌های اختیاری که روی اندروید وجود ندارند
-dontwarn org.apache.commons.compress.**
-dontwarn org.bouncycastle.**
-dontwarn org.spongycastle.**
-dontwarn com.gemalto.jp2.**
-dontwarn javax.xml.stream.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**

# yt-dlp (youtubedl-android): با Jackson و بازتاب کار می‌کند
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**

# LiteRT-LM (JNI)
-keep class com.google.ai.edge.litertlm.** { *; }

# ONNX Runtime / GenAI (JNI)
-keep class ai.onnxruntime.** { *; }

# junrar
-dontwarn org.slf4j.**

# ماژول دانلودی «تلویزیون و رادیو» از بیرون به کلاس‌های برنامه و کتابخانه‌ها دست می‌زند؛ اگر R8 روشن شد نباید حذف یا تغییرنام شوند
-keep class com.example.persianfontkeyboard.** { *; }
# فقط کتابخانه‌هایی که ماژول صدا می‌زند (و والدهای کلاس‌هایشان) کامل نگه داشته می‌شوند تا R8 بقیه را کوچک کند.
# مرحلهٔ compat در tvradio-module.yml هر کلاس یا متد گمشده را گزارش می‌دهد؛ اگر ماژول کتابخانهٔ تازه‌ای خواست اینجا اضافه شود.
-keep class androidx.activity.** { *; }
-keep class androidx.appcompat.** { *; }
-keep class androidx.biometric.** { *; }
-keep class androidx.core.** { *; }
-keep class androidx.fragment.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.savedstate.** { *; }
-keep class androidx.media3.** { *; }
-keep class androidx.recyclerview.** { *; }
-keep class androidx.security.crypto.** { *; }
-keep class androidx.work.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
# ماژول از OkHttp هم استفاده می‌کند
-keep class okhttp3.** { *; }
# ساخت کد QR در ماژول
-keep class com.google.zxing.** { *; }
