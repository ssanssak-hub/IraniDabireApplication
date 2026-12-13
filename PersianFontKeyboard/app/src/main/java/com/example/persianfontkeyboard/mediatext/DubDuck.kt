package com.example.persianfontkeyboard.mediatext

/**
 * کاهش هوشمند صدای اصلی در حالت «صدای اصلی + دوبله» هنگام ساخت فایل خروجی.
 * صدای اصلی به سه باند تقسیم می‌شود (زیر ۳۰۰، ۳۰۰ تا ۳۴۰۰، بالای ۳۴۰۰ هرتز)؛ فقط باند میانی (گفتار) همین‌که
 * دوبله حرف می‌زند با sidechaincompress شدیداً پایین می‌آید؛ صدای ماشین، پرنده و موسیقی در باندهای دیگر دست‌نخورده می‌ماند.
 */
object DubDuck {
    @Volatile var smart: Boolean = true

    fun graph(origVol: String, dubChain: String): String =
        "[0:a:0]aresample=48000,aformat=channel_layouts=stereo,volume=$origVol,acrossover=split=300 3400:order=4th[lo][mid][hi];" +
            "[1:a:0]$dubChain,aresample=48000,aformat=channel_layouts=stereo,apad,asplit=2[d1][d2];" +
            "[mid][d2]sidechaincompress=threshold=0.01:ratio=20:attack=15:release=350:makeup=1[midd];" +
            "[lo][midd][hi]amix=inputs=3:duration=first:normalize=0[amb];" +
            "[amb][d1]amix=inputs=2:duration=first:normalize=0[a]"
}
