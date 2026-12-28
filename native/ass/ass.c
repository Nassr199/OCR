/*
 * A subtitle drawn as players draw it (3.0.59): by libass, the one the app already carries inside its player's library
 * (dev.jdtech.mpv:libmpv, libass 0.17.4). Nothing is linked: the functions are looked up when first needed, and used only if
 * the library is of the version of the headers this is built with (native/ass/ass, ISC).
 *
 * A drawing (Draw) has a renderer and up to two scripts: the whole subtitle, and one line of it alone, asked where it lies on
 * the picture. It is used from one thread at a time.
 *
 * Java: com.abdulrahman.hardsubocr.core.AssDraw
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <jni.h>
#include <limits.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "ass/ass.h"

/* ------------------------------------------------------------------------------------------ the library */

#define ASS(X) X(ass_library_version) X(ass_library_init) X(ass_library_done) X(ass_set_message_cb) X(ass_set_extract_fonts) \
    X(ass_add_font) X(ass_renderer_init) X(ass_renderer_done) X(ass_set_fonts) X(ass_set_frame_size) X(ass_set_storage_size) \
    X(ass_set_cache_limits) X(ass_read_memory) X(ass_free_track) X(ass_render_frame)
#define FIELD(name) __typeof__(name) *name;
static struct { ASS(FIELD) } as;
static int ready;
static pthread_once_t once = PTHREAD_ONCE_INIT;

static int from(void *l) {
    if (!l) return 0;
#define FIND(name) if (!(as.name = (__typeof__(as.name)) dlsym(l, #name))) return 0;
    ASS(FIND)
    /* its picture and its script are the same in every version of this kind (0.17) */
    return as.ass_library_version() >> 20 == LIBASS_VERSION >> 20 && as.ass_library_version() >= 0x01701000;
}

static void look_up(void) {
    ready = from(dlopen("libmpv.so", RTLD_NOW));
#ifndef __ANDROID__
    /* (the tests of the desktop have libass by itself) */
    if (!ready) ready = from(dlopen("libass.so.9", RTLD_NOW));
#endif
}

static int usable(void) {
    pthread_once(&once, look_up);
    return ready;
}

/* ------------------------------------------------------------------------------------------ a drawing */

typedef struct {
    ASS_Library *lib;
    ASS_Renderer *r;
    ASS_Track *all, *one;
    int w, h;
    /* what was drawn last: its pictures, and the box they take */
    ASS_Image *last;
    int x0, y0, x1, y1;
    /* something else was drawn since: what comes next is new, whatever libass says of it */
    int other;
    /* what libass said of the fonts it took */
    char said[4096];
    size_t told;
} Draw;

static void hear(int level, const char *f, va_list a, void *o) {
    Draw *d = o;
    char line[512];
    if (level > 4) return;
    vsnprintf(line, sizeof line, f, a);
    if (strncmp(line, "fontselect:", 11)) return;
    size_t n = strlen(line);
    if (d->told + n + 2 > sizeof d->said) d->told = 0;
    memcpy(d->said + d->told, line, n);
    d->told += n;
    d->said[d->told++] = '\n';
    d->said[d->told] = 0;
}

static void done(Draw *d) {
    if (!d) return;
    if (d->all) as.ass_free_track(d->all);
    if (d->one) as.ass_free_track(d->one);
    if (d->r) as.ass_renderer_done(d->r);
    if (d->lib) as.ass_library_done(d->lib);
    free(d);
}

static Draw *begin(const char *family) {
    Draw *d = calloc(1, sizeof *d);
    if (!d) return NULL;
    d->lib = as.ass_library_init();
    if (!d->lib) { done(d); return NULL; }
    as.ass_set_message_cb(d->lib, hear, d);
    as.ass_set_extract_fonts(d->lib, 1);
    d->r = as.ass_renderer_init(d->lib);
    if (!d->r) { done(d); return NULL; }
    as.ass_set_fonts(d->r, NULL, family, ASS_FONTPROVIDER_AUTODETECT, NULL, 1);
    as.ass_set_cache_limits(d->r, 0, 48);
    return d;
}

/* The box of the pictures from [i] on (they are a little larger than what is on them). */
static int box(const ASS_Image *i, int *x0, int *y0, int *x1, int *y1) {
    *x0 = *y0 = INT_MAX; *x1 = *y1 = INT_MIN;
    for (; i; i = i->next) {
        if (i->w <= 0 || i->h <= 0 || (i->color & 0xFF) == 0xFF) continue;
        if (i->dst_x < *x0) *x0 = i->dst_x;
        if (i->dst_y < *y0) *y0 = i->dst_y;
        if (i->dst_x + i->w > *x1) *x1 = i->dst_x + i->w;
        if (i->dst_y + i->h > *y1) *y1 = i->dst_y + i->h;
    }
    return *x1 > *x0 && *y1 > *y0;
}

/* The box of the letters themselves and their border, to the point; no shadow. */
static int letters(const ASS_Image *i, int *x0, int *y0, int *x1, int *y1) {
    *x0 = *y0 = INT_MAX; *x1 = *y1 = INT_MIN;
    for (; i; i = i->next) {
        if (i->type == IMAGE_TYPE_SHADOW) continue;
        for (int y = 0; y < i->h; y++) {
            const uint8_t *r = i->bitmap + (size_t) y * i->stride;
            int a = 0, b = i->w - 1;
            while (a <= b && r[a] < 16) a++;
            if (a > b) continue;
            while (r[b] < 16) b--;
            if (i->dst_x + a < *x0) *x0 = i->dst_x + a;
            if (i->dst_x + b + 1 > *x1) *x1 = i->dst_x + b + 1;
            if (i->dst_y + y < *y0) *y0 = i->dst_y + y;
            if (i->dst_y + y + 1 > *y1) *y1 = i->dst_y + y + 1;
        }
    }
    return *x1 > *x0;
}

/* One picture over what is there: RGBA, the colours already multiplied by the alpha. */
static void lay(const ASS_Image *i, uint8_t *to, int x0, int y0, int w, int h) {
    const unsigned r = i->color >> 24, g = i->color >> 16 & 0xFF, b = i->color >> 8 & 0xFF, o = 255 - (i->color & 0xFF);
    if (!o) return;
    int fx = i->dst_x - x0, fy = i->dst_y - y0, cx = 0, cy = 0, cw = i->w, ch = i->h;
    if (fx < 0) { cx = -fx; cw += fx; fx = 0; }
    if (fy < 0) { cy = -fy; ch += fy; fy = 0; }
    if (fx + cw > w) cw = w - fx;
    if (fy + ch > h) ch = h - fy;
    for (int y = 0; y < ch; y++) {
        const uint8_t *s = i->bitmap + (size_t) (cy + y) * i->stride + cx;
        uint8_t *p = to + ((size_t) (fy + y) * w + fx) * 4;
        for (int x = 0; x < cw; x++, p += 4) {
            unsigned a = s[x];
            if (!a) continue;
            a = (a * o + 127) / 255;
            const unsigned n = 255 - a;
            p[0] = (uint8_t) ((r * a + p[0] * n + 127) / 255);
            p[1] = (uint8_t) ((g * a + p[1] * n + 127) / 255);
            p[2] = (uint8_t) ((b * a + p[2] * n + 127) / 255);
            p[3] = (uint8_t) (a + (p[3] * n + 127) / 255);
        }
    }
}

/* ------------------------------------------------------------------------------------------ Java */

#define JAVA(type, name) JNIEXPORT type JNICALL Java_com_abdulrahman_hardsubocr_core_AssDraw_##name

JAVA(jint, nativeVersion)(JNIEnv *e, jclass c) { return usable() ? as.ass_library_version() : 0; }

JAVA(jlong, nativeOpen)(JNIEnv *e, jclass c, jstring family) {
    if (!usable()) return 0;
    const char *f = family ? (*e)->GetStringUTFChars(e, family, NULL) : NULL;
    Draw *d = begin(f);
    if (f) (*e)->ReleaseStringUTFChars(e, family, f);
    return (jlong) (intptr_t) d;
}

JAVA(void, nativeClose)(JNIEnv *e, jclass c, jlong h) { done((Draw *) (intptr_t) h); }

/* A font beside those of the phone: libass keeps a copy of [data]. */
JAVA(void, nativeFont)(JNIEnv *e, jclass c, jlong h, jstring name, jbyteArray data) {
    Draw *d = (Draw *) (intptr_t) h;
    const char *n = (*e)->GetStringUTFChars(e, name, NULL);
    jsize size = (*e)->GetArrayLength(e, data);
    jbyte *b = (*e)->GetByteArrayElements(e, data, NULL);
    if (n && b) as.ass_add_font(d->lib, n, (const char *) b, size);
    if (b) (*e)->ReleaseByteArrayElements(e, data, b, JNI_ABORT);
    if (n) (*e)->ReleaseStringUTFChars(e, name, n);
}

/* The script [text] (UTF-8): of the whole subtitle, or [alone] of one line. Null: none. */
JAVA(jboolean, nativeScript)(JNIEnv *e, jclass c, jlong h, jbyteArray text, jboolean alone) {
    Draw *d = (Draw *) (intptr_t) h;
    ASS_Track **t = alone ? &d->one : &d->all;
    d->last = NULL;
    d->other = 1;
    if (*t) as.ass_free_track(*t);
    *t = NULL;
    if (!text) return JNI_FALSE;
    jsize size = (*e)->GetArrayLength(e, text);
    /* (it is written over as it is read) */
    char *b = malloc((size_t) size + 1);
    if (!b) return JNI_FALSE;
    (*e)->GetByteArrayRegion(e, text, 0, size, (jbyte *) b);
    b[size] = 0;
    *t = as.ass_read_memory(d->lib, b, (size_t) size, NULL);
    free(b);
    return *t != NULL;
}

/* The picture is drawn [w] by [h] points; the film's own is [film_w] by [film_h] (0: not known). */
JAVA(void, nativeSize)(JNIEnv *e, jclass c, jlong h, jint w, jint high, jint film_w, jint film_h) {
    Draw *d = (Draw *) (intptr_t) h;
    d->last = NULL;
    d->other = 1;
    d->w = w; d->h = high;
    as.ass_set_frame_size(d->r, w, high);
    as.ass_set_storage_size(d->r, film_w, film_h);
}

/*
 * What is on the picture at [ms]: 0 nothing, 1 what was there the last time it was asked for, 2 something else. [to]: the box
 * it takes (left, top, right, bottom).
 */
JAVA(jint, nativeFrame)(JNIEnv *e, jclass c, jlong h, jlong ms, jintArray to) {
    Draw *d = (Draw *) (intptr_t) h;
    int change = 0;
    d->last = d->all && d->w > 0 && d->h > 0 ? as.ass_render_frame(d->r, d->all, ms, &change) : NULL;
    if (!d->last || !box(d->last, &d->x0, &d->y0, &d->x1, &d->y1)) { d->last = NULL; d->other = 1; return 0; }
    jint b[4] = { d->x0, d->y0, d->x1, d->y1 };
    (*e)->SetIntArrayRegion(e, to, 0, 4, b);
    if (d->other) change = 2;
    d->other = 0;
    return change ? 2 : 1;
}

/* That picture, in its box: RGBA, the colours multiplied by the alpha. */
JAVA(jboolean, nativeTake)(JNIEnv *e, jclass c, jlong h, jobject into) {
    Draw *d = (Draw *) (intptr_t) h;
    if (!d->last) return JNI_FALSE;
    uint8_t *p = (*e)->GetDirectBufferAddress(e, into);
    const int w = d->x1 - d->x0, high = d->y1 - d->y0;
    const size_t size = (size_t) w * high * 4;
    if (!p || (*e)->GetDirectBufferCapacity(e, into) < (jlong) size) return JNI_FALSE;
    memset(p, 0, size);
    for (const ASS_Image *i = d->last; i; i = i->next) if (i->w > 0 && i->h > 0) lay(i, p, d->x0, d->y0, w, high);
    return JNI_TRUE;
}

/*
 * Where the line of the script given alone lies on the picture at [ms], its letters and their border: false when nothing of it
 * is there. Lines that would lie over one another are moved apart when they are drawn together, up or down: it is looked for
 * among all of them as well, and told where it is there.
 */
JAVA(jboolean, nativeWhere)(JNIEnv *e, jclass c, jlong h, jlong ms, jintArray to) {
    Draw *d = (Draw *) (intptr_t) h;
    int x0, y0, x1, y1, change;
    d->last = NULL;
    d->other = 1;
    if (!d->one || d->w <= 0 || d->h <= 0) return JNI_FALSE;
    ASS_Image *i = as.ass_render_frame(d->r, d->one, ms, &change);
    if (!letters(i, &x0, &y0, &x1, &y1)) return JNI_FALSE;
    if (d->all) {
        /* the same renderer gives the same line the same pictures, wherever it is moved to */
        typedef struct { const uint8_t *at; int w, h, x, y; uint32_t color; } Piece;
        int n = 0;
        for (const ASS_Image *k = i; k; k = k->next) n++;
        Piece *own = malloc(n * sizeof *own);
        if (own) {
            int m = 0;
            for (const ASS_Image *k = i; k; k = k->next, m++) own[m] = (Piece) { k->bitmap, k->w, k->h, k->dst_x, k->dst_y, k->color };
            for (const ASS_Image *k = as.ass_render_frame(d->r, d->all, ms, &change); k; k = k->next) {
                const ASS_Image *q = k;
                const int by = k->dst_y - own[0].y;
                for (m = 0; m < n && q; m++, q = q->next)
                    if (q->bitmap != own[m].at || q->w != own[m].w || q->h != own[m].h || q->dst_x != own[m].x || q->color != own[m].color || q->dst_y - own[m].y != by) break;
                if (m == n) { y0 += by; y1 += by; break; }
            }
            free(own);
        }
    }
    jint b[4] = { x0, y0, x1, y1 };
    (*e)->SetIntArrayRegion(e, to, 0, 4, b);
    return JNI_TRUE;
}

/* What libass said of the fonts it took since it was last asked, a line for each. */
JAVA(jstring, nativeSaid)(JNIEnv *e, jclass c, jlong h) {
    Draw *d = (Draw *) (intptr_t) h;
    /* (a font's name in it may be cut: only what Java takes for text) */
    for (size_t i = 0; i < d->told; i++) if ((unsigned char) d->said[i] >= 0x80) d->said[i] = '?';
    d->said[d->told] = 0;
    jstring s = (*e)->NewStringUTF(e, d->said);
    d->told = 0;
    return s;
}
