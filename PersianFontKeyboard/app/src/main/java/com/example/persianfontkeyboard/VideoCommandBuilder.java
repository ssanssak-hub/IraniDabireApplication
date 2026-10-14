package com.example.persianfontkeyboard;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ساخت دستور FFmpeg برای «استودیوی ساخت فیلم و زیرنویس‌گذاری».
 *
 * ترتیب پردازش تصویر: افکت رنگی ← تنظیم روشنایی/کنتراست/اشباع ← چرخش و آینه ← لوگو/واترمارک
 * ← زیرنویس (ASS) ← محو ابتدا/انتها ← سرعت ← فریم‌ریت ← اندازهٔ خروجی.
 * ترتیب صدا: صدای اصلی (بلندی، محو، سرعت) + موسیقی پس‌زمینه (بلندی، محو) ← میکس ← محدودکنندهٔ بلندی.
 *
 * برش با گزینه‌های ورودی (-ss / -t قبل از -i) انجام می‌شود؛ پس زمان‌های زیرنویس باید قبل از ساخت
 * فایل ASS به اندازهٔ زمان شروع برش جابه‌جا شوند (این کار در صفحه انجام می‌شود).
 */
public final class VideoCommandBuilder {

    private VideoCommandBuilder() { }

    /** تنظیمات یک کار پردازش؛ Serializable تا از صفحه به سرویس پیش‌زمینه برود. */
    public static final class Options implements Serializable {
        private static final long serialVersionUID = 4L;

        public String assPath;
        public String fontsDir;

        /** زنجیرهٔ فیلتر افکت رنگی (خالی = بدون افکت). */
        public String effectFilter = "";
        /** -100..100 */
        public int brightness = 0;
        /** 50..200 (درصد) */
        public int contrast = 100;
        /** 0..300 (درصد) */
        public int saturation = 100;

        /**
         * افکت رنگی انتخاب‌شده طول و عرض تصویر را عوض می‌کند (افکت «چرخش ۹۰ درجه»).
         * بدون این، اندازهٔ لوگو و کوچک‌کردن خروجی (۴۸۰p/۷۲۰p/...) با ابعاد وارونه حساب می‌شد و تصویر کش می‌آمد.
         */
        public boolean effectSwapsDims = false;

        /** 0، 90، 180 یا 270 درجه (ساعت‌گرد) */
        public int rotate = 0;
        public boolean flipH = false;
        public boolean flipV = false;

        /** 0.5 .. 2.0 */
        public double speed = 1.0;
        /** ثانیه‌های حذف‌شده از ابتدا و انتهای فیلم */
        public double trimStart = 0.0;
        public double trimEnd = 0.0;
        public boolean fadeIn = false;
        public boolean fadeOut = false;

        public String watermarkPath = null;
        /** 0..8: بالا-چپ، بالا-وسط، بالا-راست، وسط-چپ، مرکز، وسط-راست، پایین-چپ، پایین-وسط، پایین-راست */
        public int wmPosition = 8;
        /** پهنای لوگو به‌صورت درصد پهنای فیلم (۵ تا ۸۰) */
        public int wmScale = 18;
        /** ۱۰ تا ۱۰۰ */
        public int wmOpacity = 85;

        public String musicPath = null;
        /** ۰ تا ۲۰۰ درصد */
        public int musicVolume = 60;
        /** ۰ تا ۲۰۰ درصد */
        public int origVolume = 100;
        public boolean musicFadeOut = true;
        public boolean removeOriginalAudio = false;

        /** 0 بالا، 1 معمولی، 2 کم‌حجم */
        public int quality = 1;
        /** 0 = اندازهٔ اصلی؛ وگرنه ضلع کوتاه‌تر فیلم (مثلاً 720). فیلم‌ها هرگز بزرگ‌تر از اصلشان نمی‌شوند. */
        public int targetShortSide = 0;
        /** 0 = بدون تغییر */
        public int fps = 0;
    }

    /** طول بخش باقی‌مانده از فیلم اصلی پس از برش (ثانیه). */
    public static double sourceLength(double durationSec, Options o) {
        double len = durationSec - o.trimStart - o.trimEnd;
        if (len < 0.2) len = Math.max(0.2, durationSec);
        return len;
    }

    /** طول خروجی نهایی (ثانیه) با درنظرگرفتن سرعت. */
    public static double outputLength(double durationSec, Options o) {
        double sp = clamp(o.speed, 0.5, 2.0);
        return sourceLength(durationSec, o) / sp;
    }

    private static boolean trimmed(Options o) {
        return o.trimStart > 0.0 || o.trimEnd > 0.0;
    }

    /** کوتیشن امن برای پارسر آرگومان‌های FFmpegKit و bash. */
    public static String q(String v) {
        return "'" + v.replace("'", "'\\''") + "'";
    }

    private static String f(String pattern, Object... args) {
        return String.format(Locale.US, pattern, args);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int even(double v) {
        int i = (int) Math.round(v);
        if (i < 2) i = 2;
        return (i % 2 == 0) ? i : i - 1;
    }

    /** مسیر برای گزینه‌های فیلتر ass: ':' و '\' باید escape شوند. */
    static String escapeFilterPath(String p) {
        return p.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\\'");
    }

    /** زنجیرهٔ atempo برای هر سرعتی (هر فیلتر atempo فقط بین ۰٫۵ و ۲ مطمئن است). */
    static String tempoChain(double t) {
        List<String> out = new ArrayList<String>();
        double rest = t;
        while (rest > 2.0) { out.add("atempo=2.0"); rest /= 2.0; }
        while (rest < 0.5) { out.add("atempo=0.5"); rest /= 0.5; }
        out.add(f("atempo=%.5f", rest));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(out.get(i));
        }
        return sb.toString();
    }

    /**
     * @param srcW پهنای نمایشی فیلم (با درنظرگرفتن چرخش ذخیره‌شده در فایل)
     * @param srcH ارتفاع نمایشی فیلم
     */
    public static String build(String input, String output, double durationSec, boolean hasAudio,
                               int srcW, int srcH, Options o) {
        double sp = clamp(o.speed, 0.5, 2.0);
        double srcLen = sourceLength(durationSec, o);
        double outLen = srcLen / sp;

        boolean hasMusic = o.musicPath != null && o.musicPath.length() > 0;
        boolean hasWm = o.watermarkPath != null && o.watermarkPath.length() > 0;
        boolean keepOrig = hasAudio && !o.removeOriginalAudio;
        boolean hasAudioOut = keepOrig || hasMusic;

        int musicIdx = hasMusic ? 1 : -1;
        int wmIdx = hasWm ? (hasMusic ? 2 : 1) : -1;

        // ابعاد پس از چرخش
        int w = Math.max(2, srcW);
        int h = Math.max(2, srcH);
        if (o.rotate == 90 || o.rotate == 270) { int t = w; w = h; h = t; }
        if (o.effectSwapsDims) { int t = w; w = h; h = t; }

        // ---------- ورودی‌ها ----------
        StringBuilder cmd = new StringBuilder("-y");
        if (o.trimStart > 0.0) cmd.append(f(" -ss %.3f", o.trimStart));
        if (trimmed(o)) cmd.append(f(" -t %.3f", srcLen));
        cmd.append(" -i ").append(q(input));
        if (hasMusic) cmd.append(" -stream_loop -1 -i ").append(q(o.musicPath));
        if (hasWm) cmd.append(" -i ").append(q(o.watermarkPath));

        // ---------- گراف تصویر ----------
        List<String> pre = new ArrayList<String>();
        if (o.effectFilter != null && o.effectFilter.length() > 0) pre.add(o.effectFilter);
        if (o.brightness != 0 || o.contrast != 100 || o.saturation != 100) {
            pre.add(f("eq=brightness=%.3f:contrast=%.3f:saturation=%.3f",
                    clamp(o.brightness, -100, 100) / 100.0 * 0.3,
                    clamp(o.contrast, 50, 200) / 100.0,
                    clamp(o.saturation, 0, 300) / 100.0));
        }
        switch (o.rotate) {
            case 90: pre.add("transpose=1"); break;
            case 180: pre.add("hflip"); pre.add("vflip"); break;
            case 270: pre.add("transpose=2"); break;
            default: break;
        }
        if (o.flipH) pre.add("hflip");
        if (o.flipV) pre.add("vflip");

        StringBuilder g = new StringBuilder();
        g.append("[0:v]").append(join(pre, "null")).append("[v0];");
        String cur = "[v0]";

        if (hasWm) {
            int ww = even(w * clamp(o.wmScale, 5, 80) / 100.0);
            int margin = Math.max(8, (int) Math.round(w * 0.025));
            g.append(f("[%d:v]scale=%d:-2,format=rgba,colorchannelmixer=aa=%.2f[wm];", wmIdx, ww, clamp(o.wmOpacity, 10, 100) / 100.0));
            String x;
            String y;
            int col = o.wmPosition % 3;
            int row = o.wmPosition / 3;
            x = (col == 0) ? String.valueOf(margin) : (col == 1) ? "(main_w-overlay_w)/2" : "main_w-overlay_w-" + margin;
            y = (row == 0) ? String.valueOf(margin) : (row == 1) ? "(main_h-overlay_h)/2" : "main_h-overlay_h-" + margin;
            g.append(cur).append("[wm]overlay=").append(x).append(":").append(y).append("[v1];");
            cur = "[v1]";
        }

        List<String> post = new ArrayList<String>();
        if (o.assPath != null && o.assPath.length() > 0) {
            String ass = "ass=" + escapeFilterPath(o.assPath);
            if (o.fontsDir != null && o.fontsDir.length() > 0) ass += ":fontsdir=" + escapeFilterPath(o.fontsDir);
            post.add(ass);
        }
        if (o.fadeIn && srcLen > 2.5) post.add("fade=t=in:st=0:d=1");
        if (o.fadeOut && srcLen > 2.5) post.add(f("fade=t=out:st=%.3f:d=1", srcLen - 1.0));
        if (Math.abs(sp - 1.0) > 0.001) post.add(f("setpts=PTS/%.5f", sp));
        if (o.fps > 0) post.add("fps=" + o.fps);

        int shortSide = Math.min(w, h);
        if (o.targetShortSide > 0 && o.targetShortSide < shortSide) {
            double k = o.targetShortSide / (double) shortSide;
            post.add("scale=" + even(w * k) + ":" + even(h * k));
        } else {
            post.add("scale=trunc(iw/2)*2:trunc(ih/2)*2");
        }
        post.add("format=yuv420p");
        g.append(cur).append(join(post, "null")).append("[vout]");

        // ---------- گراف صدا ----------
        String audioLabel = null;
        if (hasAudioOut) {
            if (keepOrig) {
                List<String> a = new ArrayList<String>();
                a.add(f("volume=%.2f", clamp(o.origVolume, 0, 200) / 100.0));
                if (o.fadeIn && srcLen > 2.5) a.add("afade=t=in:st=0:d=1");
                if (o.fadeOut && srcLen > 2.5) a.add(f("afade=t=out:st=%.3f:d=1", srcLen - 1.0));
                if (Math.abs(sp - 1.0) > 0.001) a.add(tempoChain(sp));
                g.append(";[0:a]").append(join(a, "anull")).append("[a0]");
            }
            if (hasMusic) {
                List<String> m = new ArrayList<String>();
                m.add("aresample=44100");
                m.add(f("volume=%.2f", clamp(o.musicVolume, 0, 200) / 100.0));
                m.add("afade=t=in:st=0:d=1.5");
                if (o.musicFadeOut && outLen > 4.0) m.add(f("afade=t=out:st=%.3f:d=2", outLen - 2.0));
                g.append(f(";[%d:a]", musicIdx)).append(join(m, "anull")).append("[am]");
            }
            if (keepOrig && hasMusic) {
                g.append(";[a0][am]amix=inputs=2:duration=first:normalize=0,alimiter=limit=0.97:level=0[aout]");
            } else if (keepOrig) {
                g.append(";[a0]alimiter=limit=0.97:level=0[aout]");
            } else {
                g.append(";[am]alimiter=limit=0.97:level=0[aout]");
            }
            audioLabel = "[aout]";
        }

        cmd.append(" -filter_complex ").append(q(g.toString()));
        cmd.append(" -map ").append(q("[vout]"));
        if (audioLabel != null) cmd.append(" -map ").append(q(audioLabel));

        int[] qv = {2, 4, 8};
        String[] ab = {"192k", "160k", "112k"};
        int qi = Math.max(0, Math.min(2, o.quality));
        cmd.append(" -c:v mpeg4 -q:v ").append(qv[qi]);
        if (audioLabel != null) cmd.append(" -c:a aac -b:a ").append(ab[qi]);
        else cmd.append(" -an");
        cmd.append(f(" -t %.3f", outLen));
        cmd.append(" -movflags +faststart ").append(q(output));
        return cmd.toString();
    }

    private static String join(List<String> parts, String emptyValue) {
        if (parts.isEmpty()) return emptyValue;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
