// آزمون tinyasr روی کامپیوتر: همان آماده‌سازی صدای برنامه (تقویت + سکوت) و مقایسه با صدای خام.
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static void *slurp(const char *p, size_t *n) {
    FILE *f = fopen(p, "rb");
    if (!f) { fprintf(stderr, "cannot open %s\n", p); exit(2); }
    fseek(f, 0, SEEK_END); *n = ftell(f); rewind(f);
    void *b = malloc(*n);
    if (fread(b, 1, *n, f) != *n) exit(2);
    fclose(f);
    return b;
}

static int run(tinyasr_models *m, const float *pcm, size_t n, const char *label) {
    tinyasr_file *f = tinyasr_file_new(m, NULL, 0);
    tinyasr_file_push(f, pcm, n);
    tinyasr_file_finish(f);
    int words = 0;
    const char *piece;
    printf("%s:", label);
    while (f && (piece = tinyasr_file_next(f))) {
        printf(" %s", piece);
        if (strstr(piece, "\"text\"")) words = 1;
    }
    printf("\n");
    tinyasr_file_free(f);
    return words;
}

int main(int argc, char **argv) {
    if (argc != 4) return 2;
    size_t an, vn, sn;
    void *asr = slurp(argv[1], &an), *vad = slurp(argv[2], &vn);
    int16_t *s = slurp(argv[3], &sn);  // PCM خام 16kHz تک‌کاناله 16 بیتی
    sn /= 2;
    char err[256] = {0};
    tinyasr_models *m = tinyasr_load(asr, an, vad, vn, err, sizeof err);
    if (!m) { printf("LOAD FAILED: %s\n", err); return 1; }
    size_t lead = 8000, total = lead + sn + 32000;
    float *raw = calloc(sn, sizeof *raw), *pad = calloc(total, sizeof *pad);
    int peak = 1;
    for (size_t i = 0; i < sn; i++) if (abs(s[i]) > peak) peak = abs(s[i]);
    float gain = peak < 160 ? 1 : fminf(20, fmaxf(1, 0.7f * 32768 / peak));
    for (size_t i = 0; i < sn; i++) {
        raw[i] = s[i] / 32768.0f;
        pad[lead + i] = fmaxf(-1, fminf(1, raw[i] * gain));
    }
    run(m, raw, sn, "raw   ");
    int ok = run(m, pad, total, "padded");
    puts(ok ? "PASS" : "FAIL: no words");
    return !ok;
}
