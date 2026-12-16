# Add project specific ProGuard rules here.

# Piper روی گوشی: sherpa-onnx با بازتاب صدا زده می‌شود
-keep class com.k2fsa.sherpa.onnx.** { *; }

# ═══════════════════════════════════════════════════════════════════════════
# قوانین R8 — فقط وقتی لازم‌اند که در gradle.properties مقدار shrinkRelease=true باشد
# (پیش‌فرض خاموش است؛ در حالت خاموش این خط‌ها هیچ اثری ندارند)
# ═══════════════════════════════════════════════════════════════════════════

# کد خودِ برنامه دست‌نخورده می‌ماند (Gson/Room/Firestore/بازتاب/JNI همه به نام کلاس‌های برنامه وابسته‌اند)
-keep class com.example.persianfontkeyboard.** { *; }
-dontobfuscate

# ffmpeg-kit: کتابخانهٔ بومی کلاس‌های جاوا را با نام صدا می‌زند
-keep class com.arthenica.** { *; }

# Vosk + JNA (JNA با بازتاب و نام ساختار/متد کار می‌کند)
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-dontwarn java.awt.**

# SDK قلم سامسونگ (با Class.forName صدا زده می‌شود)
-keep class com.samsung.** { *; }

# بارگذار OpenXR، PDFBox، SVG، ZXing، Piper
-keep class org.khronos.** { *; }
-keep class com.tom_roush.** { *; }
-keep class com.caverock.androidsvg.** { *; }
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }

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
