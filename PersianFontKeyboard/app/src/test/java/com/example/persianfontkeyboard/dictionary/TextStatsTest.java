package com.example.persianfontkeyboard.dictionary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** آمار متن (بدون اندروید): واژه، حرف، حرف تکراری، نشانه‌های باستانی بیرون از BMP و حالت‌های دقیق/یکدست. */
public class TextStatsTest {

    private static String cp(int... codePoints) {
        StringBuilder sb = new StringBuilder();
        for (int c : codePoints) sb.appendCodePoint(c);
        return sb.toString();
    }

    // ───────────── حرف‌های تکراری ─────────────

    @Test
    public void repeatedLettersAreCountedExactly() {
        TextStats.Result r = TextStats.analyze("ABCAB", true);
        assertEquals(1, r.words);
        assertEquals(5, r.letters);
        assertEquals(3, r.uniqueLetters);
        assertEquals(2, r.repeatedLetterKinds);          // a و b
        assertEquals(4, r.repeatedLetterOccurrences);    // a×2 + b×2
        assertEquals(2, r.extraLetterRepeats);           // دو بارِ اضافه بر اولین‌ها
        assertEquals("a", r.letterFreq.get(0).key);
        assertEquals("b", r.letterFreq.get(1).key);      // هم‌تعدادی ← به ترتیب اولین آمدن
        assertEquals(2, r.repeatedLetters().size());
        assertEquals(1, r.singleLetters().size());
        assertEquals("c", r.singleLetters().get(0).key);
    }

    @Test
    public void persianSentence() {
        TextStats.Result r = TextStats.analyze("سلام دنیا سلام", true);
        assertEquals(3, r.words);
        assertEquals(2, r.uniqueWords);
        assertEquals(1, r.repeatedWordKinds);
        assertEquals(1, r.repeatedWordExtra);
        assertEquals(12, r.letters);
        assertEquals(7, r.uniqueLetters);
        assertEquals(4, r.repeatedLetterKinds);          // س ل ا م
        assertEquals(9, r.repeatedLetterOccurrences);    // 2+2+3+2
        assertEquals(5, r.extraLetterRepeats);
        assertEquals("ا", r.letterFreq.get(0).key);
        assertEquals(3, r.letterFreq.get(0).count);
        assertEquals("سلام", r.repeatedWords().get(0).key);
        assertEquals(2, r.repeatedWords().get(0).count);
    }

    @Test
    public void adjacentRepeatsInsideWordsOnly() {
        TextStats.Result r = TextStats.analyze("aaa bb c", true);
        assertEquals(3, r.adjacentRepeats);              // aa+aa در aaa، و bb
        assertEquals("a", r.adjacentLetters.get(0).key);
        assertEquals(2, r.adjacentLetters.get(0).count);
        assertEquals("b", r.adjacentLetters.get(1).key);
        assertEquals(1, r.adjacentLetters.get(1).count);
        // حرف آخرِ یک واژه و حرف اولِ واژهٔ بعد، تکرار پشت‌سرهم نیستند
        assertEquals(0, TextStats.analyze("ab ba", true).adjacentRepeats);
    }

    // ───────────── یکدست‌سازی و حالت دقیق ─────────────

    @Test
    public void arabicYehAndKafFoldOnlyInFoldMode() {
        assertEquals(1, TextStats.analyze("علي علی", true).uniqueWords);
        assertEquals(2, TextStats.analyze("علي علی", false).uniqueWords);
        assertEquals(1, TextStats.analyze("كتاب کتاب", true).uniqueWords);
    }

    @Test
    public void diacriticsAndTatweelIgnoredInFoldMode() {
        TextStats.Result r = TextStats.analyze("كِتـاب\nکتاب", true);
        assertEquals(8, r.letters);
        assertEquals(1, r.uniqueWords);
        // در حالت دقیق، اعراب جزو حرف است
        assertEquals(2, TextStats.analyze("كِتاب كتاب", false).uniqueWords);
    }

    @Test
    public void caseFolding() {
        TextStats.Result f = TextStats.analyze("Aa", true);
        assertEquals(1, f.uniqueLetters);
        assertEquals(1, f.repeatedLetterKinds);
        TextStats.Result e = TextStats.analyze("Aa", false);
        assertEquals(2, e.uniqueLetters);
        assertEquals(0, e.repeatedLetterKinds);
    }

    @Test
    public void foldModeUnifiesStyledUnicodeButExactModeDoesNot() {
        String mathBoldA = cp(0x1D400); // 𝐀
        assertEquals(1, TextStats.analyze("a " + mathBoldA, true).uniqueWords);
        assertEquals(2, TextStats.analyze("a " + mathBoldA, false).uniqueWords);
        // نشانه‌های دبیره‌ها روی حرف‌های یونانی/سیریلیک ساخته شده‌اند؛ در حالت دقیق دست نمی‌خورند
        String oxia = cp(0x1F71);
        String tonos = cp(0x03AC);
        assertEquals(2, TextStats.analyze(oxia + tonos, false).uniqueLetters);
        assertEquals(1, TextStats.analyze(oxia + tonos, true).uniqueLetters);
    }

    // ───────────── دبیره‌های باستانی ─────────────

    @Test
    public void oldPersianSignsAreCountedByCodePointNotByChar() {
        String a = cp(0x103A0);
        String b = cp(0x103A1);
        String c = cp(0x103A2);
        String div = cp(OLD_DIVIDER);
        String text = a + b + a + " " + div + " " + c;
        TextStats.Result r = TextStats.analyze(text, false);
        assertEquals(2, r.words);
        assertEquals(4, r.letters);
        assertEquals(3, r.uniqueLetters);
        assertEquals(1, r.repeatedLetterKinds);
        assertEquals(a, r.repeatedLetters().get(0).key);
        assertEquals(1, r.dividers);
        assertEquals(0, r.punctuation);
        assertEquals(7, r.charsWithSpaces);
        assertEquals(5, r.charsNoSpaces);
        assertTrue(text.length() > 7);                   // یعنی length() اینجا غلط می‌شمرد
        assertEquals(3, r.longestLetters);
        assertEquals(1, r.shortestLetters);
    }

    private static final int OLD_DIVIDER = TextStats.OLD_PERSIAN_DIVIDER;

    @Test
    public void combiningMarkJoinsItsLetterInExactMode() {
        // حرف پایه + نقطهٔ ترکیبی (مثل حرف‌های ساخته‌شدهٔ پهلوی کتابی) یک حرف است، نه دو حرف
        String composed = cp(0x05D0, 0x05BC);
        String plain = cp(0x05D0);
        TextStats.Result r = TextStats.analyze(composed + plain, false);
        assertEquals(1, r.words);
        assertEquals(2, r.letters);
        assertEquals(2, r.uniqueLetters);
        assertEquals(0, r.repeatedLetterKinds);
        assertEquals(1, TextStats.analyze(composed + composed, false).repeatedLetterKinds);
    }

    @Test
    public void privateUseGlyphsAreLetters() {
        TextStats.Result r = TextStats.analyze(cp(0xE000, 0xE001, 0xE000), false);
        assertEquals(3, r.letters);
        assertEquals(2, r.uniqueLetters);
        assertEquals(1, r.repeatedLetterKinds);
    }

    // ───────────── جداکننده‌ها و واژه‌ها ─────────────

    @Test
    public void zwnjKeepsWordTogetherAndIsNotLetter() {
        TextStats.Result r = TextStats.analyze("می\u200Cخواهم", true);
        assertEquals(1, r.words);
        assertEquals(7, r.letters);
        assertEquals(7, r.charsWithSpaces);
    }

    @Test
    public void zeroWidthSpaceSplitsWords() {
        assertEquals(2, TextStats.analyze("ab\u200Bcd", true).words);
    }

    @Test
    public void apostropheAndHyphenBetweenLettersStayInsideWord() {
        TextStats.Result r = TextStats.analyze("don't well-known", true);
        assertEquals(2, r.words);
        assertEquals("don't", r.wordList.get(0).text);
        assertEquals("well-known", r.wordList.get(1).text);
        assertEquals(13, r.letters);                     // 4 + 9
        assertEquals(1, r.adjacentRepeats);              // فقط «ll»
        assertEquals(0, r.punctuation);
    }

    @Test
    public void danglingHyphenIsPunctuation() {
        TextStats.Result r = TextStats.analyze("-abc- ", true);
        assertEquals(1, r.words);
        assertEquals(2, r.punctuation);
        assertEquals(3, r.letters);
    }

    @Test
    public void punctuationSplitsWords() {
        TextStats.Result r = TextStats.analyze("سلام، دنیا! «تست»", true);
        assertEquals(3, r.words);
        assertEquals(11, r.letters);
        assertEquals(4, r.punctuation);
    }

    @Test
    public void numbersAreNotWords() {
        TextStats.Result r = TextStats.analyze("abc 123 ٤٥ a1b", true);
        assertEquals(2, r.words);                        // abc و a1b
        assertEquals(2, r.numberTokens);
        assertEquals(6, r.digits);
        assertEquals(5, r.letters);
        assertEquals("a1b", r.wordList.get(1).text);
        assertEquals(2, r.wordList.get(1).letters);
    }

    // ───────────── سطر، نویسه، فهرست‌ها ─────────────

    @Test
    public void lineCountIgnoresBlankLinesAndCrLf() {
        TextStats.Result r = TextStats.analyze("a\nb\n\nc\r\nd", true);
        assertEquals(4, r.lines);
        assertEquals(4, r.words);
        assertEquals(1, TextStats.analyze("سلام", true).lines);
    }

    @Test
    public void characterCounts() {
        TextStats.Result r = TextStats.analyze("ab cd", true);
        assertEquals(5, r.charsWithSpaces);
        assertEquals(4, r.charsNoSpaces);
    }

    @Test
    public void emptyAndNullAreSafe() {
        TextStats.Result n = TextStats.analyze(null, true);
        assertTrue(n.isEmpty());
        assertEquals(0, n.words);
        assertEquals(0.0, n.averageLettersPerWord, 0.0);
        assertEquals(0.0, n.wordDiversity, 0.0);
        assertEquals("", n.longestWord);
        assertEquals(0, n.lines);
        assertTrue(TextStats.analyze("  \n \t ", false).isEmpty());
        assertFalse(TextStats.analyze("12", true).isEmpty());
    }

    @Test
    public void longestShortestAndAverage() {
        TextStats.Result r = TextStats.analyze("a abc ab abcd x", true);
        assertEquals("abcd", r.longestWord);
        assertEquals(4, r.longestLetters);
        assertEquals("a", r.shortestWord);               // هم‌طول‌ها: اولی می‌ماند
        assertEquals(1, r.shortestLetters);
        assertEquals(2.2, r.averageLettersPerWord, 1e-9);
        assertEquals(1.0, r.wordDiversity, 1e-9);
    }

    @Test
    public void repeatedWordsAndDiversity() {
        TextStats.Result r = TextStats.analyze("a b a c a", true);
        assertEquals(5, r.words);
        assertEquals(3, r.uniqueWords);
        assertEquals(0.6, r.wordDiversity, 1e-9);
        assertEquals(1, r.repeatedWords().size());
        assertEquals("a", r.repeatedWords().get(0).key);
        assertEquals(3, r.repeatedWords().get(0).count);
        assertEquals(60.0, r.wordFreq.get(0).percent, 1e-9);
    }

    @Test
    public void percentagesAreRelativeToAllLetters() {
        TextStats.Result r = TextStats.analyze("hello world", true);
        assertEquals(10, r.letters);
        assertEquals("l", r.letterFreq.get(0).key);
        assertEquals(30.0, r.letterFreq.get(0).percent, 1e-9);
        double sum = 0;
        for (TextStats.Count c : r.letterFreq) sum += c.percent;
        assertEquals(100.0, sum, 1e-9);
    }

    @Test
    public void wordListKeepsReadingOrder() {
        TextStats.Result r = TextStats.analyze("سلام دنیا", true);
        assertEquals(2, r.wordList.size());
        assertEquals("سلام", r.wordList.get(0).text);
        assertEquals(4, r.wordList.get(0).letters);
        assertEquals("دنیا", r.wordList.get(1).text);
    }

    // ───────────── کیفیت خوانش ─────────────

    @Test
    public void qualityCountsDoubtfulSigns() {
        TextStats.Quality q = TextStats.quality(new float[] {0.9f, 0.5f, 0.7f}, 0.6f);
        assertEquals(3, q.total);
        assertEquals(1, q.low);
        assertEquals(0.7, q.average, 1e-3);
        assertEquals(0.5, q.min, 1e-3);
    }

    @Test
    public void qualityIsSafeForEmptyAndOutOfRange() {
        assertEquals(0, TextStats.quality(null, 0.6f).total);
        assertEquals(0, TextStats.quality(new float[0], 0.6f).total);
        TextStats.Quality q = TextStats.quality(new float[] {1.5f, -1f}, 0.6f);
        assertEquals(0.5, q.average, 1e-9);
        assertEquals(1, q.low);
    }
}
