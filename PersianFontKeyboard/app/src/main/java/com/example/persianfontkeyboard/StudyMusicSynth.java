package com.example.persianfontkeyboard;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Random;

/**
 * سازندهٔ موسیقی بی‌کلام آرام برای مطالعه و کار هنری.
 *
 * همهٔ آهنگ‌ها به‌صورت کاملاً الگوریتمی (پیانو، پد، ناقوس، ماریمبا، کاسهٔ آوایی، باران)
 * ساخته و در فایل WAV استریو ۱۶ بیتی ذخیره می‌شوند؛ بنابراین هیچ وابستگی به FFmpeg یا
 * اینترنت ندارند و روی همهٔ گوشی‌ها کار می‌کنند. ساخت هر آهنگ کاملاً قطعی (deterministic) است.
 */
public final class StudyMusicSynth {

    public static final int SAMPLE_RATE = 22050;
    public static final int DURATION_SECONDS = 60;

    /** شناسهٔ آهنگ‌ها (برای نام فایل) و عنوان فارسی آن‌ها. */
    public static final String[] IDS = {
            "calm_piano", "focus_minimal", "night_space", "rain_piano", "watercolor", "singing_bowl"
    };
    public static final String[] TITLES = {
            "آرامش پیانوگونه", "تمرکز مینیمال", "فضای شبانه", "باران و پیانو", "آب‌رنگ (مناسب کار هنری)", "مدیتیشن کاسهٔ آوایی"
    };

    private StudyMusicSynth() { }

    public static String titleOf(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return TITLES[i];
        return id;
    }

    // ------------------------------------------------------------------------------------
    // API اصلی
    // ------------------------------------------------------------------------------------

    /** آهنگ را می‌سازد و در [out] به‌صورت WAV می‌نویسد. ابتدا در فایل موقت نوشته می‌شود تا فایل ناقص نماند. */
    public static void renderToWav(String id, File out) throws IOException {
        short[] pcm = render(id);
        File parent = out.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(out.getPath() + ".tmp");
        writeWav(tmp, pcm, SAMPLE_RATE, 2);
        if (out.exists() && !out.delete()) {
            tmp.delete();
            throw new IOException("cannot replace " + out);
        }
        if (!tmp.renameTo(out)) {
            tmp.delete();
            throw new IOException("cannot rename " + tmp);
        }
    }

    /** نمونه‌های استریوی درهم‌تنیده (L,R,L,R,...) */
    public static short[] render(String id) {
        int n = SAMPLE_RATE * DURATION_SECONDS;
        Mix m = new Mix(n);
        float wet;
        float room;
        switch (id) {
            case "focus_minimal":
                composeFocus(m);
                wet = 0.55f; room = 0.86f;
                break;
            case "night_space":
                composeNight(m);
                wet = 0.75f; room = 0.93f;
                break;
            case "rain_piano":
                composeRainPiano(m);
                wet = 0.45f; room = 0.82f;
                break;
            case "watercolor":
                composeWatercolor(m);
                wet = 0.40f; room = 0.78f;
                break;
            case "singing_bowl":
                composeBowl(m);
                wet = 0.65f; room = 0.90f;
                break;
            case "calm_piano":
            default:
                composeCalmPiano(m);
                wet = 0.50f; room = 0.84f;
                break;
        }
        Reverb.apply(m.l, m.r, wet, room, 0.35f);
        return finish(m);
    }

    // ------------------------------------------------------------------------------------
    // ترکیب‌بندی آهنگ‌ها
    // ------------------------------------------------------------------------------------

    private static final int[][] CALM_CHORDS = {
            {48, 55, 59, 64, 67},   // Cmaj7
            {45, 52, 55, 60, 64},   // Am7
            {41, 48, 52, 57, 60},   // Fmaj7
            {43, 50, 55, 59, 62}    // G6/9 (سبک)
    };

    private static void composeCalmPiano(Mix m) {
        Random rnd = new Random(1101);
        int[] penta = {72, 74, 76, 79, 81, 84, 79, 76};
        double chordLen = 4.0;
        int chords = (DURATION_SECONDS - 6) / 4;
        for (int c = 0; c < chords; c++) {
            int[] ch = CALM_CHORDS[c % CALM_CHORDS.length];
            double t0 = 1.0 + c * chordLen;
            addPad(m, t0 - 0.2, chordLen + 1.6, ch[0] + 12, 0.050f, 0.15f, 1.6, 2.2);
            addPad(m, t0 - 0.2, chordLen + 1.6, ch[2] + 12, 0.034f, 0.7f, 1.8, 2.2);
            addPiano(m, t0, ch[0] - 12, 4.5, 0.45f, 0.5f);
            // آرپژ آرام: بالا رفتن و برگشتن
            int[] order = {1, 2, 3, 4, 3, 2, 3, 4};
            for (int k = 0; k < order.length; k++) {
                double tt = t0 + 0.5 * (k + 1);
                float pan = 0.35f + 0.3f * (k % 3) / 2f;
                addPiano(m, tt, ch[order[k]], 3.0, 0.22f + 0.04f * rnd.nextFloat(), pan);
            }
            // ملودی پراکنده
            if (c >= 1 && rnd.nextFloat() < 0.8f) {
                int note = penta[rnd.nextInt(penta.length)];
                addPiano(m, t0 + 0.0, note, 3.5, 0.33f, 0.6f);
                if (rnd.nextFloat() < 0.6f) {
                    int note2 = penta[rnd.nextInt(penta.length)];
                    addPiano(m, t0 + 2.0, note2, 3.0, 0.29f, 0.45f);
                }
            }
        }
    }

    private static void composeFocus(Mix m) {
        Random rnd = new Random(2202);
        int[][] ch = {
                {45, 52, 59, 64},   // Am(add9)
                {41, 48, 57, 64},   // Fmaj7(add#11) سبک
                {48, 55, 59, 62},   // C/G
                {43, 50, 57, 62}    // Gsus
        };
        int[] bellScale = {69, 72, 74, 76, 79, 81, 84};
        int blocks = (DURATION_SECONDS - 6) / 8;
        for (int b = 0; b < blocks; b++) {
            int[] c = ch[b % ch.length];
            double t0 = 0.5 + b * 8.0;
            for (int i = 0; i < c.length; i++) {
                addPad(m, t0, 10.0, c[i], 0.060f - 0.006f * i, 0.2f + 0.2f * i, 3.0, 3.5);
            }
        }
        double t = 2.0;
        while (t < DURATION_SECONDS - 7) {
            int note = bellScale[rnd.nextInt(bellScale.length)];
            addBell(m, t, note, 6.0, 0.13f + 0.05f * rnd.nextFloat(), 0.2f + 0.6f * rnd.nextFloat());
            t += 2.2 + rnd.nextFloat() * 3.3;
        }
    }

    private static void composeNight(Mix m) {
        Random rnd = new Random(3303);
        int[][] ch = {
                {38, 45, 50, 53, 57},   // Dm9 (D2 A2 D3 F3 A3)
                {34, 41, 46, 50, 53},   // Bbmaj7
                {43, 50, 55, 58, 62},   // Gm7
                {45, 52, 57, 60, 64}    // Am
        };
        int blocks = (DURATION_SECONDS - 4) / 10;
        for (int b = 0; b < blocks; b++) {
            int[] c = ch[b % ch.length];
            double t0 = 0.0 + b * 10.0;
            for (int i = 0; i < c.length; i++) {
                addPad(m, t0, 13.0, c[i], 0.070f - 0.008f * i, 0.1f + 0.2f * i, 4.0, 5.0);
            }
        }
        int[] shimmer = {74, 77, 81, 84, 86, 89};
        double t = 3.0;
        while (t < DURATION_SECONDS - 8) {
            int note = shimmer[rnd.nextInt(shimmer.length)];
            addBell(m, t, note, 7.0, 0.060f + 0.03f * rnd.nextFloat(), rnd.nextFloat());
            t += 4.0 + rnd.nextFloat() * 4.0;
        }
    }

    private static void composeRainPiano(Mix m) {
        Random rnd = new Random(4404);
        int[][] ch = {
                {45, 52, 57, 60, 64},   // Am
                {41, 48, 53, 57, 60},   // F
                {48, 55, 60, 64, 67},   // C
                {43, 50, 55, 59, 62}    // G
        };
        int[] mel = {69, 72, 74, 76, 72, 71, 67, 64};
        addRain(m, 0.38f, 5151);
        int chords = (DURATION_SECONDS - 6) / 4;
        for (int c = 0; c < chords; c++) {
            int[] cc = ch[c % ch.length];
            double t0 = 1.0 + c * 4.0;
            addPiano(m, t0, cc[0], 4.5, 0.40f, 0.45f);
            addPiano(m, t0 + 0.02, cc[2], 4.0, 0.26f, 0.5f);
            addPiano(m, t0 + 0.06, cc[3], 4.0, 0.24f, 0.55f);
            addPiano(m, t0 + 0.11, cc[4], 4.0, 0.22f, 0.6f);
            if (rnd.nextFloat() < 0.85f) {
                int n1 = mel[rnd.nextInt(mel.length)];
                addPiano(m, t0 + 1.5, n1, 3.5, 0.30f, 0.5f);
            }
            if (rnd.nextFloat() < 0.55f) {
                int n2 = mel[rnd.nextInt(mel.length)];
                addPiano(m, t0 + 2.75, n2, 3.0, 0.27f, 0.5f);
            }
        }
    }

    private static void composeWatercolor(Mix m) {
        Random rnd = new Random(5505);
        int[] penta = {67, 69, 71, 74, 76, 79, 81, 83, 86};
        int[] bass = {43, 40, 38, 45};
        double beat = 60.0 / 84.0;
        int steps = (int) ((DURATION_SECONDS - 6) / (beat / 2.0));
        for (int s = 0; s < steps; s++) {
            double t = 0.5 + s * (beat / 2.0) + ((s % 2 == 1) ? beat * 0.08 : 0.0);
            int bar = s / 8;
            if (s % 8 == 0) {
                int bn = bass[bar % bass.length];
                addPad(m, t, 7.0, bn + 12, 0.045f, 0.4f, 1.5, 2.5);
                addPad(m, t, 7.0, bn + 19, 0.030f, 0.6f, 1.8, 2.5);
                addMarimba(m, t, bn, 2.2, 0.50f, 0.5f);
            }
            if (s % 2 == 0 || rnd.nextFloat() < 0.35f) {
                if (rnd.nextFloat() < 0.78f) {
                    int idx = rnd.nextInt(penta.length);
                    addMarimba(m, t, penta[idx], 1.8, 0.24f + 0.12f * rnd.nextFloat(), 0.2f + 0.6f * rnd.nextFloat());
                }
            }
        }
    }

    private static void composeBowl(Mix m) {
        Random rnd = new Random(6606);
        addPad(m, 0.0, 66.0, 38, 0.060f, 0.35f, 6.0, 6.0);
        addPad(m, 0.0, 66.0, 45, 0.050f, 0.65f, 7.0, 6.0);
        addPad(m, 3.0, 62.0, 50, 0.030f, 0.5f, 8.0, 6.0);
        int[] bowls = {62, 69, 74, 57, 66};
        double t = 1.5;
        int i = 0;
        while (t < DURATION_SECONDS - 10) {
            addBowl(m, t, bowls[i % bowls.length], 11.0, 0.30f, 0.3f + 0.4f * rnd.nextFloat());
            i++;
            t += 7.0 + rnd.nextFloat() * 3.0;
        }
    }

    // ------------------------------------------------------------------------------------
    // سازها
    // ------------------------------------------------------------------------------------

    private static double hz(double midi) {
        return 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
    }

    private static final int TABLE_SIZE = 8192;
    private static final float[] SIN = new float[TABLE_SIZE + 1];
    static {
        for (int i = 0; i <= TABLE_SIZE; i++) SIN[i] = (float) Math.sin(2.0 * Math.PI * i / TABLE_SIZE);
    }

    /** sin(2π·x) برای x در [0،1) با درون‌یابی خطی از جدول */
    private static float sin01(double x) {
        double p = (x - Math.floor(x)) * TABLE_SIZE;
        int i = (int) p;
        float f = (float) (p - i);
        return SIN[i] + (SIN[i + 1] - SIN[i]) * f;
    }

    /** تقسیم توان بین دو کانال؛ pan بین ۰ (چپ) و ۱ (راست) */
    private static float panL(float pan) { return (float) Math.cos(pan * Math.PI / 2.0); }
    private static float panR(float pan) { return (float) Math.sin(pan * Math.PI / 2.0); }

    private static final float[] PIANO_AMP = {1.00f, 0.52f, 0.30f, 0.17f, 0.09f};

    private static void addPiano(Mix m, double start, double midi, double dur, float vel, float pan) {
        double f = hz(midi);
        double decay = Math.max(0.8, Math.min(5.0, 2.6 * Math.pow(261.0 / f, 0.55)));
        int s0 = (int) (start * SAMPLE_RATE);
        int len = (int) (Math.min(dur + decay, 9.0) * SAMPLE_RATE);
        float gl = panL(pan), gr = panR(pan);
        double[] ph = new double[PIANO_AMP.length * 2];
        double[] inc = new double[PIANO_AMP.length * 2];
        for (int k = 0; k < PIANO_AMP.length; k++) {
            int h = k + 1;
            double fk = f * h * Math.sqrt(1.0 + 0.00018 * h * h);
            if (fk > 0.45 * SAMPLE_RATE) fk = 0.45 * SAMPLE_RATE;
            inc[2 * k] = fk / SAMPLE_RATE;
            inc[2 * k + 1] = fk * 1.0007 / SAMPLE_RATE;
        }
        double releaseStart = dur;
        for (int i = 0; i < len; i++) {
            int idx = s0 + i;
            if (idx < 0) continue;
            if (idx >= m.n) break;
            double t = (double) i / SAMPLE_RATE;
            double attack = 1.0 - Math.exp(-t / 0.004);
            double env = attack * Math.exp(-t / decay);
            if (t > releaseStart) env *= Math.exp(-(t - releaseStart) / 0.35);
            if (env < 1e-5 && t > 0.05) break;
            float sum = 0f;
            for (int k = 0; k < PIANO_AMP.length; k++) {
                double kd = Math.exp(-t * 0.55 * k / decay);
                float a = (float) (PIANO_AMP[k] * kd);
                float v = sin01(ph[2 * k]);
                ph[2 * k] += inc[2 * k];
                if (k < 2) {
                    v = 0.55f * v + 0.45f * sin01(ph[2 * k + 1]);
                    ph[2 * k + 1] += inc[2 * k + 1];
                }
                sum += a * v;
            }
            // ضربهٔ چکش (نویز کوتاه)
            float thump = 0f;
            if (t < 0.02) {
                thump = (m.rnd.nextFloat() * 2f - 1f) * (float) Math.exp(-t / 0.006) * 0.25f;
            }
            float o = (float) (env * sum + thump * env) * vel * 0.55f;
            m.l[idx] += o * gl;
            m.r[idx] += o * gr;
        }
    }

    private static void addPad(Mix m, double start, double dur, double midi, float vel, float pan,
                               double attack, double release) {
        double f = hz(midi);
        int s0 = (int) (start * SAMPLE_RATE);
        int len = (int) ((dur + release) * SAMPLE_RATE);
        float gl = panL(pan), gr = panR(pan);
        final int partials = 4;
        double[] amp = {1.0, 0.42, 0.22, 0.12};
        double[] detune = {0.997, 1.003};
        double[] ph = new double[partials * 2];
        double lfoPhase = (midi * 0.137) % 1.0;
        double lfoInc = 0.12 / SAMPLE_RATE;
        for (int i = 0; i < len; i++) {
            int idx = s0 + i;
            if (idx < 0) continue;
            if (idx >= m.n) break;
            double t = (double) i / SAMPLE_RATE;
            double env;
            if (t < attack) {
                double x = t / attack;
                env = x * x * (3.0 - 2.0 * x);
            } else if (t > dur) {
                double x = 1.0 - (t - dur) / release;
                if (x <= 0.0) break;
                env = x * x * (3.0 - 2.0 * x);
            } else {
                env = 1.0;
            }
            lfoPhase += lfoInc;
            double trem = 1.0 + 0.12 * sin01(lfoPhase);
            float sum = 0f;
            for (int k = 0; k < partials; k++) {
                double fk = f * (k + 1);
                if (fk > 0.45 * SAMPLE_RATE) continue;
                for (int d = 0; d < 2; d++) {
                    ph[2 * k + d] += fk * detune[d] / SAMPLE_RATE;
                    sum += (float) (amp[k] * sin01(ph[2 * k + d]));
                }
            }
            float o = (float) (sum * env * trem) * vel * 0.5f;
            m.l[idx] += o * gl;
            m.r[idx] += o * gr;
        }
    }

    private static final double[] BELL_RATIO = {1.0, 2.76, 5.40, 8.93};
    private static final double[] BELL_AMP = {1.0, 0.45, 0.22, 0.10};

    private static void addBell(Mix m, double start, double midi, double dur, float vel, float pan) {
        addPartials(m, start, hz(midi), dur, vel, pan, BELL_RATIO, BELL_AMP, 0.005, dur * 0.42, 0.45f);
    }

    private static final double[] MARIMBA_RATIO = {1.0, 3.93, 9.2};
    private static final double[] MARIMBA_AMP = {1.0, 0.30, 0.08};

    private static void addMarimba(Mix m, double start, double midi, double dur, float vel, float pan) {
        addPartials(m, start, hz(midi), dur, vel, pan, MARIMBA_RATIO, MARIMBA_AMP, 0.003, 0.55 + 6.0 / Math.max(1.0, hz(midi) / 100.0) * 0.12, 0.6f);
    }

    private static final double[] BOWL_RATIO = {1.0, 2.71, 5.15, 8.4};
    private static final double[] BOWL_AMP = {1.0, 0.55, 0.28, 0.12};

    private static void addBowl(Mix m, double start, double midi, double dur, float vel, float pan) {
        // دو نوسان‌گر کمی ناهم‌فرکانس برای «ضربان» شبیه کاسهٔ واقعی
        double f = hz(midi);
        addPartials(m, start, f, dur, vel * 0.6f, pan, BOWL_RATIO, BOWL_AMP, 0.02, dur * 0.35, 0.8f);
        addPartials(m, start, f * 1.004, dur, vel * 0.5f, pan, BOWL_RATIO, BOWL_AMP, 0.03, dur * 0.35, 0.8f);
    }

    private static void addPartials(Mix m, double start, double f, double dur, float vel, float pan,
                                    double[] ratio, double[] amp, double attack, double decay, float upperDecayScale) {
        int s0 = (int) (start * SAMPLE_RATE);
        int len = (int) (dur * SAMPLE_RATE);
        float gl = panL(pan), gr = panR(pan);
        double[] ph = new double[ratio.length];
        for (int i = 0; i < len; i++) {
            int idx = s0 + i;
            if (idx < 0) continue;
            if (idx >= m.n) break;
            double t = (double) i / SAMPLE_RATE;
            double att = (t < attack) ? t / attack : 1.0;
            float sum = 0f;
            for (int k = 0; k < ratio.length; k++) {
                double fk = f * ratio[k];
                if (fk > 0.45 * SAMPLE_RATE) continue;
                ph[k] += fk / SAMPLE_RATE;
                double kd = Math.exp(-t * (1.0 + upperDecayScale * k) / decay);
                sum += (float) (amp[k] * kd * sin01(ph[k]));
            }
            // محو انتهایی نرم تا بریدگی شنیده نشود
            double tail = dur - t;
            double fade = tail < 0.3 ? tail / 0.3 : 1.0;
            float o = (float) (sum * att * fade) * vel * 0.6f;
            m.l[idx] += o * gl;
            m.r[idx] += o * gr;
        }
    }

    /** صدای باران: نویز صورتی فیلترشده + قطره‌های کوتاه. level بین ۰ تا ۱ */
    private static void addRain(Mix m, float level, long seed) {
        Random r = new Random(seed);
        for (int ch = 0; ch < 2; ch++) {
            float[] buf = (ch == 0) ? m.l : m.r;
            double b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
            double hp = 0, lp = 0;
            double mod = 1.0;
            for (int i = 0; i < m.n; i++) {
                double w = r.nextDouble() * 2.0 - 1.0;
                b0 = 0.99886 * b0 + w * 0.0555179;
                b1 = 0.99332 * b1 + w * 0.0750759;
                b2 = 0.96900 * b2 + w * 0.1538520;
                b3 = 0.86650 * b3 + w * 0.3104856;
                b4 = 0.55000 * b4 + w * 0.5329522;
                b5 = -0.7616 * b5 - w * 0.0168980;
                double pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362) * 0.11;
                b6 = w * 0.115926;
                // بالاگذر ساده (حذف غرش) و پایین‌گذر ملایم
                hp += 0.015 * (pink - hp);
                double x = pink - hp;
                lp += 0.55 * (x - lp);
                if ((i & 2047) == 0) mod = 0.8 + 0.2 * r.nextDouble();
                buf[i] += (float) (lp * mod) * level * 0.35f;
            }
            // قطره‌های ریز
            int drops = DURATION_SECONDS * 9;
            for (int d = 0; d < drops; d++) {
                int pos = r.nextInt(m.n - 800);
                double fr = 1800 + r.nextDouble() * 2600;
                float a = (0.02f + 0.05f * r.nextFloat()) * level;
                for (int j = 0; j < 700; j++) {
                    double t = (double) j / SAMPLE_RATE;
                    buf[pos + j] += (float) (a * Math.exp(-t / 0.006) * sin01(fr * t));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // میکس، ریورب، خروجی
    // ------------------------------------------------------------------------------------

    private static final class Mix {
        final int n;
        final float[] l;
        final float[] r;
        final Random rnd = new Random(77);

        Mix(int n) {
            this.n = n;
            this.l = new float[n];
            this.r = new float[n];
        }
    }

    /** ریورب به‌سبک Freeverb (۸ فیلتر شانه‌ای + ۴ فیلتر همه‌گذر برای هر کانال) */
    private static final class Reverb {
        private static final int[] COMB = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        private static final int[] ALLPASS = {556, 441, 341, 225};
        private static final int SPREAD = 23;

        static void apply(float[] l, float[] r, float wet, float room, float damp) {
            int n = l.length;
            float scale = SAMPLE_RATE / 44100f;
            float feedback = 0.70f + 0.28f * room;
            float d1 = damp;
            float d2 = 1f - damp;
            float[][] combBuf = new float[16][];
            int[] combIdx = new int[16];
            float[] combStore = new float[16];
            for (int i = 0; i < 8; i++) {
                combBuf[i] = new float[Math.max(8, Math.round(COMB[i] * scale))];
                combBuf[i + 8] = new float[Math.max(8, Math.round((COMB[i] + SPREAD) * scale))];
            }
            float[][] apBuf = new float[8][];
            int[] apIdx = new int[8];
            for (int i = 0; i < 4; i++) {
                apBuf[i] = new float[Math.max(8, Math.round(ALLPASS[i] * scale))];
                apBuf[i + 4] = new float[Math.max(8, Math.round((ALLPASS[i] + SPREAD) * scale))];
            }
            float[] outL = new float[n];
            float[] outR = new float[n];
            for (int i = 0; i < n; i++) {
                float in = (l[i] + r[i]) * 0.015f;
                float sumL = 0f;
                float sumR = 0f;
                for (int c = 0; c < 16; c++) {
                    float[] b = combBuf[c];
                    int ix = combIdx[c];
                    float o = b[ix];
                    combStore[c] = o * d2 + combStore[c] * d1;
                    b[ix] = in + combStore[c] * feedback;
                    ix++;
                    if (ix >= b.length) ix = 0;
                    combIdx[c] = ix;
                    if (c < 8) sumL += o; else sumR += o;
                }
                for (int a = 0; a < 8; a++) {
                    float[] b = apBuf[a];
                    int ix = apIdx[a];
                    float bo = b[ix];
                    float inp = (a < 4) ? sumL : sumR;
                    float o = -inp + bo;
                    b[ix] = inp + bo * 0.5f;
                    ix++;
                    if (ix >= b.length) ix = 0;
                    apIdx[a] = ix;
                    if (a < 4) sumL = o; else sumR = o;
                }
                outL[i] = sumL;
                outR[i] = sumR;
            }
            for (int i = 0; i < n; i++) {
                l[i] += outL[i] * wet * 3.0f;
                r[i] += outR[i] * wet * 3.0f;
            }
        }
    }

    /** پایین‌گذر ملایم، محو ابتدا/انتها، نرمال‌سازی و تبدیل به PCM ۱۶ بیتی استریو */
    private static short[] finish(Mix m) {
        int n = m.n;
        float a = (float) Math.exp(-2.0 * Math.PI * 8500.0 / SAMPLE_RATE);
        float yl = 0f, yr = 0f;
        for (int i = 0; i < n; i++) {
            yl = a * yl + (1f - a) * m.l[i];
            yr = a * yr + (1f - a) * m.r[i];
            m.l[i] = yl;
            m.r[i] = yr;
        }
        int fadeIn = (int) (1.5 * SAMPLE_RATE);
        int fadeOut = (int) (4.0 * SAMPLE_RATE);
        for (int i = 0; i < n; i++) {
            float g = 1f;
            if (i < fadeIn) g = (float) i / fadeIn;
            int fromEnd = n - 1 - i;
            if (fromEnd < fadeOut) g = Math.min(g, (float) fromEnd / fadeOut);
            m.l[i] *= g;
            m.r[i] *= g;
        }
        float peak = 1e-6f;
        for (int i = 0; i < n; i++) {
            peak = Math.max(peak, Math.max(Math.abs(m.l[i]), Math.abs(m.r[i])));
        }
        float gain = 0.80f / peak;
        short[] out = new short[n * 2];
        for (int i = 0; i < n; i++) {
            out[2 * i] = clip16(m.l[i] * gain);
            out[2 * i + 1] = clip16(m.r[i] * gain);
        }
        return out;
    }

    private static short clip16(float v) {
        int s = Math.round(v * 32767f);
        if (s > 32767) s = 32767;
        if (s < -32768) s = -32768;
        return (short) s;
    }

    static void writeWav(File file, short[] interleaved, int rate, int channels) throws IOException {
        int dataBytes = interleaved.length * 2;
        OutputStream os = new BufferedOutputStream(new FileOutputStream(file), 1 << 16);
        try {
            byte[] h = new byte[44];
            putTag(h, 0, "RIFF");
            putInt(h, 4, 36 + dataBytes);
            putTag(h, 8, "WAVE");
            putTag(h, 12, "fmt ");
            putInt(h, 16, 16);
            putShort(h, 20, 1);
            putShort(h, 22, channels);
            putInt(h, 24, rate);
            putInt(h, 28, rate * channels * 2);
            putShort(h, 32, channels * 2);
            putShort(h, 34, 16);
            putTag(h, 36, "data");
            putInt(h, 40, dataBytes);
            os.write(h);
            byte[] chunk = new byte[1 << 15];
            int ci = 0;
            for (short s : interleaved) {
                chunk[ci++] = (byte) (s & 0xFF);
                chunk[ci++] = (byte) ((s >> 8) & 0xFF);
                if (ci == chunk.length) {
                    os.write(chunk, 0, ci);
                    ci = 0;
                }
            }
            if (ci > 0) os.write(chunk, 0, ci);
        } finally {
            os.close();
        }
    }

    private static void putTag(byte[] b, int o, String t) {
        for (int i = 0; i < 4; i++) b[o + i] = (byte) t.charAt(i);
    }

    private static void putInt(byte[] b, int o, int v) {
        b[o] = (byte) (v & 0xFF);
        b[o + 1] = (byte) ((v >> 8) & 0xFF);
        b[o + 2] = (byte) ((v >> 16) & 0xFF);
        b[o + 3] = (byte) ((v >> 24) & 0xFF);
    }

    private static void putShort(byte[] b, int o, int v) {
        b[o] = (byte) (v & 0xFF);
        b[o + 1] = (byte) ((v >> 8) & 0xFF);
    }
}
