package com.example.persianfontkeyboard

/**
 * افکت‌های رنگ و تصویر فیلم. هر افکت یک زنجیرهٔ فیلتر FFmpeg است که روی FFmpeg ۶ آزمایش شده
 * و همهٔ افکت‌ها با هم تفاوت دارند (بدون مورد تکراری).
 */
class VideoFx(val id: String, val title: String, val filter: String)

object VideoFxLibrary {
    val all: List<VideoFx> = listOf(
        VideoFx("none", "بدون افکت", ""),
        VideoFx("bw", "سیاه‌وسفید", "hue=s=0"),
        VideoFx("sepia", "سپیا", "colorchannelmixer=.393:.769:.189:0:.349:.686:.168:0:.272:.534:.131"),
        VideoFx("bright", "روشن", "eq=brightness=0.10"),
        VideoFx("dark", "تیره", "eq=brightness=-0.10"),
        VideoFx("contrast", "کنتراست بالا", "eq=contrast=1.3:saturation=1.1"),
        VideoFx("vivid", "رنگ‌های زنده", "eq=saturation=1.6:contrast=1.08"),
        VideoFx("muted", "رنگ ملایم", "eq=saturation=0.6"),
        VideoFx("warm", "گرم", "colorbalance=rs=.15:gs=.03:bs=-.12"),
        VideoFx("cool", "سرد", "colorbalance=rs=-.10:bs=.15"),
        VideoFx("teal_orange", "تیل و نارنجی (سینمایی)", "colorbalance=rs=.12:bs=-.1:rh=.1:bh=-.08:bm=.06,eq=contrast=1.12:saturation=1.15"),
        VideoFx("vintage", "وینتیج", "curves=preset=vintage"),
        VideoFx("old_film", "فیلم قدیمی", "colorchannelmixer=.393:.769:.189:0:.349:.686:.168:0:.272:.534:.131,noise=alls=14:allf=t+u,vignette=PI/4"),
        VideoFx("vignette", "وینیت", "vignette=PI/4"),
        VideoFx("sharpen", "شارپ", "unsharp=5:5:1.0:5:5:0.0"),
        VideoFx("soft", "محو ملایم", "gblur=sigma=1.5"),
        VideoFx("dream", "رویایی (درخشان)", "eq=brightness=0.05:saturation=1.2,gblur=sigma=0.8,curves=preset=lighter"),
        VideoFx("negative", "نگاتیو", "negate"),
        VideoFx("grain", "دانهٔ فیلم", "noise=alls=16:allf=t+u"),
        VideoFx("cross", "کراس‌پراسس", "curves=preset=cross_process"),
        VideoFx("strong_contrast", "کنتراست قوی", "curves=preset=strong_contrast"),
        VideoFx("darker_curve", "دراماتیک تیره", "curves=preset=darker,eq=contrast=1.15"),
        VideoFx("lighter_curve", "روشن و هوایی", "curves=preset=lighter,eq=saturation=0.9"),
        VideoFx("edge", "طرح خطی (لبه)", "edgedetect=mode=colormix:high=0.3"),
        VideoFx("pixel", "پیکسلی", "scale=iw/12:ih/12,scale=iw*12:ih*12:flags=neighbor"),
        VideoFx("mirror_h", "آینه افقی", "hflip"),
        VideoFx("mirror_v", "آینه عمودی", "vflip"),
        VideoFx("rot90", "چرخش ۹۰ درجه", "transpose=1"),
        VideoFx("rot180", "چرخش ۱۸۰ درجه", "hflip,vflip"),
        VideoFx("gray_soft", "خاکستری ملایم", "hue=s=0.2,eq=contrast=1.05"),
        VideoFx("blue_tone", "تُن آبی", "colorbalance=bs=.2:bm=.1:rs=-.1"),
        VideoFx("green_tone", "تُن سبز", "colorbalance=gs=.18:gm=.08"),
        VideoFx("purple_tone", "تُن بنفش", "colorbalance=rs=.12:bs=.18"),
        VideoFx("night", "شب", "eq=brightness=-0.08:saturation=0.7,colorbalance=bs=.18:bm=.1"),
        VideoFx("sunset", "غروب", "colorbalance=rs=.2:gs=.04:bs=-.15,eq=saturation=1.2"),
        VideoFx("fade_look", "محو و مات", "eq=contrast=0.85:brightness=0.06:saturation=0.75"),
        VideoFx("glow", "نورانی", "eq=gamma=1.15:saturation=1.2,curves=preset=lighter")
    )

    fun byId(id: String?): VideoFx = all.firstOrNull { it.id == id } ?: all[0]
}
