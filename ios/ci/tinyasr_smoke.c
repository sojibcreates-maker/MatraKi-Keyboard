/* CI smoke test of the pinned tinyasr + Bangla model on Apple arm64 (macOS): streams a 16 kHz mono PCM16 WAV through a
 * live session in 100 ms pieces (+1 s of silence) and prints every event array and the time it took.
 * Usage: tinyasr_smoke bn.tzf silero_vad.onnx test.wav */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "tinyasr.h"

static unsigned char *slurp(const char *p, size_t *n) {
    FILE *f = fopen(p, "rb"); if (!f) return NULL;
    fseek(f, 0, SEEK_END); *n = (size_t)ftell(f); fseek(f, 0, SEEK_SET);
    unsigned char *b = malloc(*n); if (fread(b, 1, *n, f) != *n) { fclose(f); free(b); return NULL; }
    fclose(f); return b;
}

int main(int argc, char **argv) {
    if (argc < 4) return 2;
    char err[512] = {0};
    printf("tinyasr version %u\n", tinyasr_version());
    struct timespec t0, t1; clock_gettime(CLOCK_MONOTONIC, &t0);
    tinyasr_models *m = tinyasr_load_file(argv[1], argv[2], err, sizeof err);
    if (!m) { printf("load failed: %s\n", err); return 1; }
    clock_gettime(CLOCK_MONOTONIC, &t1);
    printf("loaded in %.2f s, chunk %u ms, languages:", (t1.tv_sec - t0.tv_sec) + (t1.tv_nsec - t0.tv_nsec) / 1e9, tinyasr_chunk_ms(m));
    for (uint32_t i = 0; i < tinyasr_lang_count(m); i++) printf(" %s", tinyasr_lang(m, i));
    printf("\n");
    tinyasr_set_threads(m, 2);
    tinyasr_session *s = tinyasr_session_new(m, "bn", NULL, 0, 0, err, sizeof err);
    if (!s) { printf("session failed: %s\n", err); return 1; }
    size_t n; unsigned char *w = slurp(argv[3], &n);
    if (!w) { printf("no wav\n"); return 1; }
    size_t i = 12, off = 0, len = 0;
    while (i + 8 <= n) {
        size_t sz = w[i + 4] | w[i + 5] << 8 | w[i + 6] << 16 | (size_t)w[i + 7] << 24;
        if (!memcmp(w + i, "data", 4)) { off = i + 8; len = sz; break; }
        i += 8 + sz;
    }
    size_t ns = len / 2 + 16000;
    float *pcm = calloc(ns, sizeof(float));
    for (size_t k = 0; k < len / 2; k++) pcm[k] = (short)(w[off + 2 * k] | w[off + 2 * k + 1] << 8) / 32768.0f;
    clock_gettime(CLOCK_MONOTONIC, &t0);
    for (size_t k = 0; k < ns; k += 1600) {
        const char *ev = tinyasr_session_push(s, pcm + k, ns - k < 1600 ? ns - k : 1600);
        if (ev && strcmp(ev, "[]")) printf("push %s\n", ev);
    }
    printf("finish %s\n", tinyasr_session_finish(s));
    clock_gettime(CLOCK_MONOTONIC, &t1);
    printf("audio %.2f s decoded in %.2f s\n", ns / 16000.0, (t1.tv_sec - t0.tv_sec) + (t1.tv_nsec - t0.tv_nsec) / 1e9);
    tinyasr_session_free(s); tinyasr_free(m);
    return 0;
}
