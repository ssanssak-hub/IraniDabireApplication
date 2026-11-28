package com.example.persianfontkeyboard.dictionary;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * آمار متن: واژه‌ها، حرف‌ها و حرف‌های تکراری. هستهٔ مشترک «ترجمه با واقعیت افزوده»، «عکس کتیبه» و
 * «جستجو با عکس کتیبه»؛ بدون هیچ وابستگی به اندروید، پس با تست واحد معمولی بررسی می‌شود.
 *
 * <p>تعریف‌ها (همه با کدپوینت، نه با {@code length}؛ چون نشانه‌های باستانی مثل پارسی باستان
 * بیرون از BMP‌اند و در جاوا دو واحد char می‌شوند):
 * <ul>
 *   <li><b>حرف</b>: یک نویسهٔ حرفی (یا نشانهٔ فونتِ دبیره‌ها در ناحیهٔ خصوصی) همراه با
 *       نشانه‌های ترکیبیِ چسبیده به آن. «ب» با «بِ» در حالت دقیق دو حرف جدا هستند.</li>
 *   <li><b>واژه</b>: دنبالهٔ پیوسته‌ای که دست‌کم یک حرف دارد. فاصله، نشانه‌گذاری، نمادها و جداکنندهٔ
 *       واژهٔ پارسی باستان (U+103D0) واژه را می‌شکنند. نیم‌فاصله (ZWNJ) و ZWJ واژه را نمی‌شکنند
 *       («می‌خواهم» یک واژه است). آپاستروف و خط‌تیره میان دو حرف («don't»، «well-known») هم نمی‌شکنند.</li>
 *   <li><b>حرف تکراری</b>: حرفی که بیش از یک‌بار در کل متن آمده؛ شمارش هر حرف دقیق است.</li>
 *   <li><b>تکرار پشت‌سرهم</b>: دو حرف یکسانِ کنار هم درون یک واژه (مثل «ll» در «well»).</li>
 * </ul>
 *
 * <p>حالت {@code fold=true} (متن فارسی/لاتین): یونی‌کد با NFKC یکدست می‌شود، ي/ى ← ی و ك ← ک،
 * حروف لاتین کوچک می‌شوند، اعراب و کشیده نادیده‌اند. حالت {@code fold=false} (دبیره‌های باستانی):
 * هیچ‌چیز یکی گرفته نمی‌شود و فقط نشانه‌های ترکیبی به حرفِ پیش از خود می‌چسبند.
 */
public final class TextStats {

    /** جداکنندهٔ واژه در پارسی باستان. */
    public static final int OLD_PERSIAN_DIVIDER = 0x103D0;

    private TextStats() {}

    // ───────────────────────── نتیجه‌ها ─────────────────────────

    /** یک حرف یا واژه با تعداد دقیق تکرارش و سهمش (درصد) از کل. */
    public static final class Count {
        public final String key;
        public final int count;
        public final double percent;

        Count(String key, int count, double percent) {
            this.key = key;
            this.count = count;
            this.percent = percent;
        }
    }

    /** یک واژه به ترتیب آمدن در متن و تعداد حرف‌هایش. */
    public static final class WordInfo {
        public final String text;
        public final int letters;

        WordInfo(String text, int letters) {
            this.text = text;
            this.letters = letters;
        }
    }

    /** کیفیت خوانش نشانه‌ها (برای عکس کتیبه): میانگین و تعداد نشانه‌های مشکوک. */
    public static final class Quality {
        public final int total;
        public final int low;
        public final double average;
        public final double min;

        Quality(int total, int low, double average, double min) {
            this.total = total;
            this.low = low;
            this.average = average;
            this.min = min;
        }
    }

    public static final class Result {
        /** نویسه‌ها با فاصله (بدون شکستن سطر و نویسه‌های نامرئی). */
        public final int charsWithSpaces;
        public final int charsNoSpaces;
        /** سطرهایی که چیزی (حرف یا عدد) در آن‌هاست. */
        public final int lines;

        public final int words;
        public final int uniqueWords;
        /** چند واژهٔ متفاوت بیش از یک‌بار آمده‌اند. */
        public final int repeatedWordKinds;
        /** واژه‌ها منهای یکتاها: چند بار واژه‌ای که قبلاً آمده بود دوباره آمد. */
        public final int repeatedWordExtra;
        /** تکه‌هایی که فقط عدد هستند (واژه حساب نمی‌شوند). */
        public final int numberTokens;

        public final int letters;
        public final int uniqueLetters;
        /** چند حرفِ متفاوت بیش از یک‌بار آمده‌اند. */
        public final int repeatedLetterKinds;
        /** مجموع دفعاتی که همان حرف‌های تکراری آمده‌اند. */
        public final int repeatedLetterOccurrences;
        /** حرف‌ها منهای یکتاها: چند بار حرفی که قبلاً آمده بود دوباره آمد. */
        public final int extraLetterRepeats;
        /** جفت حرف یکسانِ کنار هم درون واژه‌ها. */
        public final int adjacentRepeats;

        public final int digits;
        /** نشانه‌گذاری و نمادها (به‌جز جداکنندهٔ واژهٔ پارسی باستان). */
        public final int punctuation;
        public final int dividers;

        public final double averageLettersPerWord;
        /** یکتا ÷ کل واژه‌ها (۰ تا ۱). */
        public final double wordDiversity;
        public final String longestWord;
        public final int longestLetters;
        public final String shortestWord;
        public final int shortestLetters;

        /** همهٔ حرف‌ها، پرتکرارترین اول (هم‌تعدادی‌ها به ترتیب اولین آمدن). */
        public final List<Count> letterFreq;
        public final List<Count> wordFreq;
        /** حرف‌هایی که پشت‌سرهم تکرار شده‌اند، با تعداد جفت‌ها. */
        public final List<Count> adjacentLetters;
        /** همهٔ واژه‌ها به ترتیب آمدن در متن. */
        public final List<WordInfo> wordList;

        private Result(Acc a, List<Count> letterFreq, List<Count> wordFreq,
                       List<Count> adjacentLetters, List<WordInfo> wordList) {
            this.charsWithSpaces = a.charsWithSpaces;
            this.charsNoSpaces = a.charsNoSpaces;
            this.lines = a.lines;
            this.words = a.words;
            this.uniqueWords = wordFreq.size();
            int rwKinds = 0;
            for (Count c : wordFreq) if (c.count >= 2) rwKinds++;
            this.repeatedWordKinds = rwKinds;
            this.repeatedWordExtra = a.words - wordFreq.size();
            this.numberTokens = a.numberTokens;
            this.letters = a.letters;
            this.uniqueLetters = letterFreq.size();
            int rlKinds = 0;
            int rlOcc = 0;
            for (Count c : letterFreq) {
                if (c.count >= 2) {
                    rlKinds++;
                    rlOcc += c.count;
                }
            }
            this.repeatedLetterKinds = rlKinds;
            this.repeatedLetterOccurrences = rlOcc;
            this.extraLetterRepeats = a.letters - letterFreq.size();
            this.adjacentRepeats = a.adjacentRepeats;
            this.digits = a.digits;
            this.punctuation = a.punctuation;
            this.dividers = a.dividers;
            this.averageLettersPerWord = a.words == 0 ? 0.0 : (double) a.letters / a.words;
            this.wordDiversity = a.words == 0 ? 0.0 : (double) wordFreq.size() / a.words;

            String longest = "";
            int longestN = 0;
            String shortest = "";
            int shortestN = 0;
            boolean first = true;
            for (WordInfo w : wordList) {
                if (first || w.letters > longestN) {
                    longest = w.text;
                    longestN = w.letters;
                }
                if (first || w.letters < shortestN) {
                    shortest = w.text;
                    shortestN = w.letters;
                }
                first = false;
            }
            this.longestWord = longest;
            this.longestLetters = longestN;
            this.shortestWord = shortest;
            this.shortestLetters = shortestN;

            this.letterFreq = Collections.unmodifiableList(letterFreq);
            this.wordFreq = Collections.unmodifiableList(wordFreq);
            this.adjacentLetters = Collections.unmodifiableList(adjacentLetters);
            this.wordList = Collections.unmodifiableList(wordList);
        }

        /** فقط حرف‌هایی که بیش از یک‌بار آمده‌اند (پرتکرارترین اول). */
        public List<Count> repeatedLetters() {
            return atLeastTwice(letterFreq);
        }

        /** فقط حرف‌هایی که دقیقاً یک‌بار آمده‌اند. */
        public List<Count> singleLetters() {
            List<Count> out = new ArrayList<Count>();
            for (Count c : letterFreq) if (c.count == 1) out.add(c);
            return out;
        }

        /** فقط واژه‌هایی که بیش از یک‌بار آمده‌اند. */
        public List<Count> repeatedWords() {
            return atLeastTwice(wordFreq);
        }

        /** هیچ واژه، حرف یا عددی در متن نیست. */
        public boolean isEmpty() {
            return words == 0 && letters == 0 && numberTokens == 0;
        }

        private static List<Count> atLeastTwice(List<Count> all) {
            List<Count> out = new ArrayList<Count>();
            for (Count c : all) if (c.count >= 2) out.add(c);
            return out;
        }
    }

    // ───────────────────────── ورودی اصلی ─────────────────────────

    /**
     * @param text متن (می‌تواند چندسطری باشد؛ null و خالی مجاز است)
     * @param fold true برای متن فارسی/لاتین؛ false برای دبیره‌های باستانی که هر نشانه باید دقیق بماند
     */
    public static Result analyze(String text, boolean fold) {
        String src = text == null ? "" : text;
        if (fold) src = Normalizer.normalize(src, Normalizer.Form.NFKC);
        int[] cps = codePoints(src);

        Run run = new Run();
        Tok tok = new Tok();
        boolean lineHasContent = false;

        for (int i = 0; i < cps.length; i++) {
            int cp = cps[i];
            int type = Character.getType(cp);

            // شکستن سطر
            if (cp == '\n' || cp == '\r' || cp == 0x0085
                    || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) {
                run.endToken(tok);
                if (lineHasContent) run.acc.lines++;
                lineHasContent = false;
                continue;
            }

            // نویسه‌های نامرئی (ZWNJ، ZWJ، علامت جهت، BOM…): شمرده نمی‌شوند و واژه را نمی‌شکنند.
            // فقط فاصلهٔ صفر‌عرض (U+200B) واژه را می‌شکند.
            if (type == Character.FORMAT) {
                if (cp == 0x200B) run.endToken(tok);
                continue;
            }

            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                run.acc.charsWithSpaces++;
                run.endToken(tok);
                continue;
            }
            if (type == Character.CONTROL) {
                run.endToken(tok);
                continue;
            }

            run.acc.charsWithSpaces++;
            run.acc.charsNoSpaces++;

            // کشیدهٔ فارسی (ـ) تزئینی است، نه حرف
            if (cp == 0x0640) continue;

            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                    || type == Character.COMBINING_SPACING_MARK) {
                if (fold && isArabicDiacritic(cp)) continue;
                // نشانهٔ ترکیبی به حرفِ پیش از خود می‌چسبد؛ اگر حرفی باز نیست، بی‌صاحب است و نادیده می‌ماند
                if (tok.cluster.length() > 0) tok.cluster.appendCodePoint(cp);
                continue;
            }

            if (isLetterLike(cp, type)) {
                tok.flushCluster();
                tok.cluster.appendCodePoint(fold ? foldCodePoint(cp) : cp);
                lineHasContent = true;
                continue;
            }

            if (type == Character.DECIMAL_DIGIT_NUMBER || type == Character.LETTER_NUMBER
                    || type == Character.OTHER_NUMBER) {
                tok.flushCluster();
                tok.text.appendCodePoint(cp);
                tok.numbers++;
                run.acc.digits++;
                lineHasContent = true;
                continue;
            }

            // آپاستروف/خط‌تیره میان دو حرف: درون واژه می‌ماند ولی حرف شمرده نمی‌شود
            if (isJoiner(cp) && tok.cluster.length() > 0 && i + 1 < cps.length
                    && isLetterLike(cps[i + 1], Character.getType(cps[i + 1]))) {
                tok.flushCluster();
                tok.text.appendCodePoint(cp);
                tok.clusters.add(null); // مرز: تکرار پشت‌سرهم از روی آن رد نمی‌شود
                continue;
            }

            // هر نشانه‌گذاری یا نماد دیگر: واژه را می‌شکند
            run.endToken(tok);
            if (cp == OLD_PERSIAN_DIVIDER) run.acc.dividers++;
            else run.acc.punctuation++;
        }
        run.endToken(tok);
        if (lineHasContent) run.acc.lines++;

        return new Result(
                run.acc,
                toCounts(run.letterMap, run.acc.letters),
                toCounts(run.wordMap, run.acc.words),
                toCounts(run.adjacentMap, run.acc.adjacentRepeats),
                run.wordList);
    }

    /**
     * کیفیت خوانش از روی امتیاز (۰ تا ۱) هر نشانه.
     *
     * @param lowBelow نشانه‌ای که امتیازش کمتر از این باشد «مشکوک» است
     */
    public static Quality quality(float[] scores, float lowBelow) {
        if (scores == null || scores.length == 0) return new Quality(0, 0, 0.0, 0.0);
        double sum = 0.0;
        double min = Double.MAX_VALUE;
        int low = 0;
        for (float s : scores) {
            double v = Math.max(0.0, Math.min(1.0, s));
            sum += v;
            if (v < min) min = v;
            if (v < lowBelow) low++;
        }
        return new Quality(scores.length, low, sum / scores.length, min);
    }

    // ───────────────────────── جزئیات داخلی ─────────────────────────

    private static final class Acc {
        int charsWithSpaces;
        int charsNoSpaces;
        int lines;
        int words;
        int numberTokens;
        int letters;
        int adjacentRepeats;
        int digits;
        int punctuation;
        int dividers;
    }

    /** واژهٔ در حال ساخت. */
    private static final class Tok {
        /** متن واژه (حرف‌ها، رقم‌ها و پیوندهای درون‌واژه) به همان ترتیب. */
        final StringBuilder text = new StringBuilder();
        /** حرفِ در حال ساخت (پایه + نشانه‌های ترکیبی). */
        final StringBuilder cluster = new StringBuilder();
        /** حرف‌های پایان‌یافته؛ null = مرزِ پیوند (آپاستروف/خط‌تیره). */
        final List<String> clusters = new ArrayList<String>();
        int numbers;

        void flushCluster() {
            if (cluster.length() == 0) return;
            String c = cluster.toString();
            clusters.add(c);
            text.append(c);
            cluster.setLength(0);
        }

        void reset() {
            text.setLength(0);
            cluster.setLength(0);
            clusters.clear();
            numbers = 0;
        }
    }

    /** وضعیت جاری شمارش. */
    private static final class Run {
        final Acc acc = new Acc();
        final Map<String, int[]> letterMap = new LinkedHashMap<String, int[]>();
        final Map<String, int[]> wordMap = new LinkedHashMap<String, int[]>();
        final Map<String, int[]> adjacentMap = new LinkedHashMap<String, int[]>();
        final List<WordInfo> wordList = new ArrayList<WordInfo>();

        void endToken(Tok t) {
            t.flushCluster();
            int letters = 0;
            for (String c : t.clusters) if (c != null) letters++;

            if (letters > 0) {
                String word = t.text.toString();
                acc.words++;
                acc.letters += letters;
                bump(wordMap, word);
                wordList.add(new WordInfo(word, letters));
                String prev = null;
                for (String c : t.clusters) {
                    if (c == null) {
                        prev = null;
                        continue;
                    }
                    bump(letterMap, c);
                    if (c.equals(prev)) {
                        acc.adjacentRepeats++;
                        bump(adjacentMap, c);
                    }
                    prev = c;
                }
            } else if (t.numbers > 0) {
                acc.numberTokens++;
            }
            t.reset();
        }

        private static void bump(Map<String, int[]> m, String k) {
            int[] n = m.get(k);
            if (n == null) m.put(k, new int[] {1});
            else n[0]++;
        }
    }

    private static List<Count> toCounts(Map<String, int[]> m, int total) {
        List<Count> out = new ArrayList<Count>(m.size());
        for (Map.Entry<String, int[]> e : m.entrySet()) {
            int n = e.getValue()[0];
            out.add(new Count(e.getKey(), n, total == 0 ? 0.0 : n * 100.0 / total));
        }
        // مرتب‌سازی پایدار است؛ پس هم‌تعدادی‌ها به ترتیب اولین آمدن می‌مانند
        Collections.sort(out, new Comparator<Count>() {
            @Override
            public int compare(Count a, Count b) {
                return b.count - a.count;
            }
        });
        return out;
    }

    private static int[] codePoints(String s) {
        int[] out = new int[s.codePointCount(0, s.length())];
        int n = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            out[n++] = cp;
            i += Character.charCount(cp);
        }
        return out;
    }

    /** حرف واقعی، یا نشانه‌ای در ناحیهٔ خصوصی (جای گلیف دبیره‌های فونت اپلیکیشن). */
    private static boolean isLetterLike(int cp, int type) {
        if (cp == 0x0640) return false;
        return Character.isLetter(cp) || type == Character.PRIVATE_USE;
    }

    private static boolean isJoiner(int cp) {
        return cp == '\'' || cp == 0x2019 || cp == '-' || cp == 0x2010 || cp == 0x2011;
    }

    private static int foldCodePoint(int cp) {
        switch (cp) {
            case 0x064A: // ي
            case 0x0649: // ى
                return 0x06CC; // ی
            case 0x0643: // ك
                return 0x06A9; // ک
            default:
                return Character.toLowerCase(cp);
        }
    }

    /** اعراب و نشانه‌های قرآنی عربی/فارسی (فتحه، کسره، تشدید، سکون، الف خنجری، …). */
    private static boolean isArabicDiacritic(int cp) {
        return (cp >= 0x064B && cp <= 0x065F) || cp == 0x0670
                || (cp >= 0x06D6 && cp <= 0x06DC) || (cp >= 0x06DF && cp <= 0x06E4)
                || cp == 0x06E7 || cp == 0x06E8 || (cp >= 0x06EA && cp <= 0x06ED);
    }
}
