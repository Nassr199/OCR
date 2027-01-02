/*
 * A film's sound and the subtitles inside it (3.0.54), read through the FFmpeg libraries the app already carries for its
 * player (dev.jdtech.mpv:libmpv, FFmpeg 8.1). Nothing is linked: the functions are looked up when first needed, and used
 * only if the libraries are of the major versions of the headers this is built with (native/film/ffmpeg).
 *
 * The sound comes out as one channel of 16 000 samples a second, the first sample at the film's time 0, whatever the file
 * holds: gaps in it are filled with silence, so a sample's place always is its time. Where the film has a channel of its
 * own for what is said (the centre of 5.1 and 7.1), that one is what is heard, with little of the others.
 *
 * 3.0.58: and its picture, for the films the phone itself does not read (video.h).
 *
 * Java: com.abdulrahman.hardsubocr.core.Film
 */
#define _GNU_SOURCE
#define _FILE_OFFSET_BITS 64
#include <dlfcn.h>
#include <errno.h>
#include <math.h>
#include <pthread.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/frame.h>
#include <libavutil/mem.h>
#include <libswresample/swresample.h>
#include <libswscale/swscale.h>

#define RATE 16000

/* ------------------------------------------------------------------------------------------ the libraries */

#define FORMAT(X) X(avformat_version) X(avformat_alloc_context) X(avformat_open_input) X(avformat_find_stream_info) \
    X(avformat_close_input) X(av_read_frame) X(av_seek_frame) X(avio_alloc_context) X(avio_context_free) \
    X(avformat_index_get_entries_count) X(avformat_index_get_entry)
#define CODEC(X) X(avcodec_version) X(avcodec_find_decoder) X(avcodec_alloc_context3) X(avcodec_parameters_to_context) \
    X(avcodec_open2) X(avcodec_send_packet) X(avcodec_receive_frame) X(avcodec_free_context) X(avcodec_flush_buffers) X(avcodec_get_name) \
    X(av_packet_alloc) X(av_packet_free) X(av_packet_unref)
#define UTIL(X) X(avutil_version) X(av_malloc) X(av_free) X(av_dict_get) X(av_frame_alloc) X(av_frame_free) X(av_frame_unref) \
    X(av_channel_layout_copy) X(av_channel_layout_uninit) X(av_channel_layout_compare) X(av_channel_layout_default) \
    X(av_channel_layout_index_from_channel)
#define SWR(X) X(swresample_version) X(swr_alloc_set_opts2) X(swr_set_matrix) X(swr_init) X(swr_convert) X(swr_get_delay) X(swr_free)
#define SWS(X) X(swscale_version) X(sws_getCachedContext) X(sws_freeContext) X(sws_getCoefficients) X(sws_setColorspaceDetails) X(sws_scale)

#define FIELD(name) __typeof__(name) *name;
static struct { FORMAT(FIELD) CODEC(FIELD) UTIL(FIELD) SWR(FIELD) SWS(FIELD) } ff;
/* the libraries are there for the sound and the subtitles; and for the picture as well */
static int ready, ready_picture;
static pthread_once_t once = PTHREAD_ONCE_INIT;

static void look_up(void) {
    void *u = dlopen("libavutil.so", RTLD_NOW), *s = dlopen("libswresample.so", RTLD_NOW);
    void *c = dlopen("libavcodec.so", RTLD_NOW), *f = dlopen("libavformat.so", RTLD_NOW);
    if (!u || !s || !c || !f) return;
#define FROM_F(name) if (!(ff.name = (__typeof__(ff.name)) dlsym(f, #name))) return;
#define FROM_C(name) if (!(ff.name = (__typeof__(ff.name)) dlsym(c, #name))) return;
#define FROM_U(name) if (!(ff.name = (__typeof__(ff.name)) dlsym(u, #name))) return;
#define FROM_S(name) if (!(ff.name = (__typeof__(ff.name)) dlsym(s, #name))) return;
    FORMAT(FROM_F) CODEC(FROM_C) UTIL(FROM_U) SWR(FROM_S)
    ready = ff.avformat_version() >> 16 == LIBAVFORMAT_VERSION_MAJOR && ff.avcodec_version() >> 16 == LIBAVCODEC_VERSION_MAJOR
        && ff.avutil_version() >> 16 == LIBAVUTIL_VERSION_MAJOR && ff.swresample_version() >> 16 == LIBSWRESAMPLE_VERSION_MAJOR;
    void *w = ready ? dlopen("libswscale.so", RTLD_NOW) : NULL;
    if (!w) return;
#define FROM_W(name) if (!(ff.name = (__typeof__(ff.name)) dlsym(w, #name))) return;
    SWS(FROM_W)
    ready_picture = ff.swscale_version() >> 16 == LIBSWSCALE_VERSION_MAJOR;
}

static int usable(void) {
    pthread_once(&once, look_up);
    return ready;
}

/* ------------------------------------------------------------------------------------------ the file */

typedef struct {
    int fd;
    int64_t at, size;
    AVFormatContext *f;
    AVIOContext *io;
    AVPacket *p;
    /* the film's time 0 in microseconds of the file's clock, as the player counts it */
    int64_t zero;
    /* the sound */
    int sound;
    AVCodecContext *c;
    SwrContext *r;
    AVFrame *a;
    AVChannelLayout layout;
    int rate, format, flushed;
    int64_t made;       /* samples given, or waiting, so far */
    int64_t silent;     /* silence owed before the samples waiting */
    int64_t drop;       /* samples to leave out: their time has passed */
    float *wait;
    int waiting, from, room;
    /* a subtitle of pictures: when the one on the screen came */
    int64_t shown;
    int ended;
    /* the picture; [raw]: the times are told as the file has them, none of them guessed */
    struct Video *v;
    int raw;
} Film;

static void video_close(Film *m);
static int only_places(Film *m);

static int take(void *o, uint8_t *b, int n) {
    Film *m = o;
    ssize_t k;
    do k = pread(m->fd, b, (size_t) n, (off_t) m->at); while (k < 0 && errno == EINTR);
    if (k < 0) return AVERROR(errno);
    if (k == 0) return AVERROR_EOF;
    m->at += k;
    return (int) k;
}

static int64_t go(void *o, int64_t to, int how) {
    Film *m = o;
    how &= ~AVSEEK_FORCE;
    if (how == AVSEEK_SIZE) return m->size;
    if (how == SEEK_CUR) to += m->at;
    else if (how == SEEK_END) to += m->size;
    else if (how != SEEK_SET) return AVERROR(EINVAL);
    if (to < 0) return AVERROR(EINVAL);
    return m->at = to;
}

static void film_close(Film *m) {
    if (!m) return;
    video_close(m);
    if (m->r) ff.swr_free(&m->r);
    if (m->c) ff.avcodec_free_context(&m->c);
    if (m->a) ff.av_frame_free(&m->a);
    if (m->p) ff.av_packet_free(&m->p);
    ff.av_channel_layout_uninit(&m->layout);
    if (m->f) ff.avformat_close_input(&m->f);
    if (m->io) { ff.av_free(m->io->buffer); ff.avio_context_free(&m->io); }
    free(m->wait);
    if (m->fd >= 0) close(m->fd);
    free(m);
}

/* The file open at [fd]; [raw]: none of the times it does not have is guessed. */
static Film *opened(int fd, int raw) {
    Film *m = calloc(1, sizeof *m);
    if (!m) return NULL;
    m->sound = -1;
    m->shown = -1;
    m->fd = dup(fd);
    m->size = m->fd < 0 ? -1 : (int64_t) lseek(m->fd, 0, SEEK_END);
    unsigned char *b = m->size > 0 ? ff.av_malloc(1 << 18) : NULL;
    if (b && !(m->io = ff.avio_alloc_context(b, 1 << 18, 0, m, take, NULL, go))) ff.av_free(b);
    if (m->io) m->f = ff.avformat_alloc_context();
    m->p = m->f ? ff.av_packet_alloc() : NULL;
    if (!m->p) { film_close(m); return NULL; }
    m->f->pb = m->io;
    m->f->max_analyze_duration = 2 * AV_TIME_BASE;
    /* on failure the context is freed and set to null by it */
    if (ff.avformat_open_input(&m->f, NULL, NULL, NULL) < 0) { film_close(m); return NULL; }
    m->raw = raw;
    if (raw) m->f->flags |= AVFMT_FLAG_NOFILLIN;
    if (ff.avformat_find_stream_info(m->f, NULL) < 0) { film_close(m); return NULL; }
    m->zero = m->f->start_time != AV_NOPTS_VALUE && m->f->start_time > 0 ? m->f->start_time : 0;
    return m;
}

/* The film whose file is open at [fd], which stays the caller's; [picture]: for its picture. */
static Film *film_open(int fd, int picture) {
    if (!usable() || (picture && !ready_picture)) return NULL;
    Film *m = opened(fd, 0);
    if (!m || !picture || !only_places(m)) return m;
    /* one that may have no times but places (video.h) is opened again to be read as it is; where it begins is what was found the first time */
    int64_t zero = m->zero;
    film_close(m);
    m = opened(fd, 1);
    if (m) m->zero = zero;
    return m;
}

static int64_t micro(Film *m, int stream, int64_t t) {
    AVRational b = m->f->streams[stream]->time_base;
    return (int64_t) llround((double) t * b.num / b.den * 1e6) - m->zero;
}

/* Only one stream is read from here on: the others' packets are passed over. */
static void only(Film *m, int stream) {
    for (unsigned k = 0; k < m->f->nb_streams; k++) m->f->streams[k]->discard = (int) k == stream ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
}

/* ------------------------------------------------------------------------------------------ its sound */

static int sound_open(Film *m, int stream) {
    if (stream < 0 || stream >= (int) m->f->nb_streams || m->sound >= 0) return -1;
    AVCodecParameters *q = m->f->streams[stream]->codecpar;
    if (q->codec_type != AVMEDIA_TYPE_AUDIO) return -1;
    const AVCodec *d = ff.avcodec_find_decoder(q->codec_id);
    if (!d) return -2;
    m->c = ff.avcodec_alloc_context3(d);
    m->a = ff.av_frame_alloc();
    if (!m->c || !m->a || ff.avcodec_parameters_to_context(m->c, q) < 0) return -3;
    m->c->pkt_timebase = m->f->streams[stream]->time_base;
    if (ff.avcodec_open2(m->c, d, NULL) < 0) return -4;
    only(m, stream);
    m->sound = stream;
    return 0;
}

/* From this frame's kind of sound to ours: again whenever it changes (a film may go from stereo to 5.1 and back). */
static int adapt(Film *m, AVFrame *a) {
    if (m->r && a->sample_rate == m->rate && a->format == m->format && ff.av_channel_layout_compare(&a->ch_layout, &m->layout) == 0) return 0;
    if (m->r) ff.swr_free(&m->r);
    AVChannelLayout one = AV_CHANNEL_LAYOUT_MONO, in = {0};
    if (a->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC || a->ch_layout.nb_channels < 1) ff.av_channel_layout_default(&in, a->ch_layout.nb_channels > 0 ? a->ch_layout.nb_channels : 1);
    else if (ff.av_channel_layout_copy(&in, &a->ch_layout) < 0) return -1;
    int n = in.nb_channels, ok = ff.swr_alloc_set_opts2(&m->r, &one, AV_SAMPLE_FMT_FLT, RATE, &in, a->format, a->sample_rate, 0, NULL) >= 0;
    int centre = ff.av_channel_layout_index_from_channel(&in, AV_CHAN_FRONT_CENTER), low = ff.av_channel_layout_index_from_channel(&in, AV_CHAN_LOW_FREQUENCY);
    if (ok && n > 2 && n <= 64 && centre >= 0) {
        double w[64];
        for (int k = 0; k < n; k++) w[k] = k == centre ? 1.0 : k == low ? 0.0 : 0.12;
        ok = ff.swr_set_matrix(m->r, w, n) >= 0;
    }
    ff.av_channel_layout_uninit(&in);
    ok = ok && ff.swr_init(m->r) >= 0;
    if (!ok) { if (m->r) ff.swr_free(&m->r); return -1; }
    ff.av_channel_layout_uninit(&m->layout);
    if (ff.av_channel_layout_copy(&m->layout, &a->ch_layout) < 0) return -1;
    m->rate = a->sample_rate;
    m->format = a->format;
    return 0;
}

/* The next samples into m->wait; 0 at the end. */
static int more(Film *m) {
    m->waiting = m->from = 0;
    for (;;) {
        int e = ff.avcodec_receive_frame(m->c, m->a);
        if (e == AVERROR(EAGAIN)) {
            e = m->flushed ? AVERROR_EOF : ff.av_read_frame(m->f, m->p);
            if (e < 0) {
                /* the end, or a file cut short: what the decoder still holds */
                if (m->flushed) return 0;
                m->flushed = 1;
                ff.avcodec_send_packet(m->c, NULL);
                continue;
            }
            /* a broken packet is passed over: its time stays silent */
            if (m->p->stream_index == m->sound) ff.avcodec_send_packet(m->c, m->p);
            ff.av_packet_unref(m->p);
            continue;
        }
        if (e < 0) {
            if (e == AVERROR_EOF || m->flushed) return 0;
            continue;
        }
        AVFrame *a = m->a;
        if (a->nb_samples < 1 || a->sample_rate < 1 || adapt(m, a) < 0) { ff.av_frame_unref(a); continue; }
        int64_t t = a->best_effort_timestamp;
        if (t != AV_NOPTS_VALUE) {
            int64_t want = llround(micro(m, m->sound, t) * (RATE / 1e6)), off = want - (m->made + ff.swr_get_delay(m->r, RATE));
            /* a tenth of a second out and more is a gap, or sound over sound; more than a quarter of an hour, a broken clock */
            if (off > RATE / 10 && off < (int64_t) RATE * 900) m->silent = off;
            else if (off < -RATE / 10 && off > -(int64_t) RATE * 900) m->drop = -off;
        }
        int room = (int) ((int64_t) a->nb_samples * RATE / a->sample_rate) + 256;
        if (room > m->room) {
            float *w = realloc(m->wait, sizeof(float) * (size_t) room);
            if (!w) { ff.av_frame_unref(a); return 0; }
            m->wait = w;
            m->room = room;
        }
        uint8_t *out[1] = {(uint8_t *) m->wait};
        int n = ff.swr_convert(m->r, out, m->room, (const uint8_t **) a->extended_data, a->nb_samples);
        ff.av_frame_unref(a);
        if (n < 0) continue;
        if (m->drop > 0) {
            int k = m->drop < n ? (int) m->drop : n;
            m->drop -= k;
            m->from = k;
        }
        m->waiting = n - m->from;
        m->made += m->silent + m->waiting;
        if (m->waiting + m->silent > 0) return 1;
    }
}

/* Up to [n] samples; fewer only at the end. */
static int sound_read(Film *m, float *out, int n) {
    if (m->sound < 0) return -1;
    int had = 0;
    while (had < n) {
        if (m->silent > 0) {
            int k = m->silent < n - had ? (int) m->silent : n - had;
            memset(out + had, 0, sizeof(float) * (size_t) k);
            m->silent -= k;
            had += k;
        } else if (m->waiting > 0) {
            int k = m->waiting < n - had ? m->waiting : n - had;
            memcpy(out + had, m->wait + m->from, sizeof(float) * (size_t) k);
            m->from += k;
            m->waiting -= k;
            had += k;
        } else if (!more(m)) break;
    }
    return had;
}

/* ------------------------------------------------------------------------------------------ its subtitles */

typedef struct { uint8_t *b; size_t n, room; int bad; } Bytes;

static void put(Bytes *o, const void *b, size_t n) {
    if (o->bad) return;
    if (o->n + n > o->room) {
        size_t r = (o->n + n) * 2 + 256;
        uint8_t *g = realloc(o->b, r);
        if (!g) { o->bad = 1; return; }
        o->b = g;
        o->room = r;
    }
    if (n) memcpy(o->b + o->n, b, n);
    o->n += n;
}

static void put32(Bytes *o, int64_t v) {
    int32_t x = v > INT32_MAX ? INT32_MAX : v < INT32_MIN ? INT32_MIN : (int32_t) v;
    uint8_t b[4] = {(uint8_t) x, (uint8_t) (x >> 8), (uint8_t) (x >> 16), (uint8_t) (x >> 24)};
    put(o, b, 4);
}

static void put_line(Bytes *o, int64_t from, int64_t to, const uint8_t *t, int n) {
    if (to <= from || n < 0) return;
    put32(o, from / 1000);
    put32(o, to / 1000);
    put32(o, n);
    put(o, t, (size_t) n);
}

/* 1: written, 2: pictures (only when they are shown can be known), 0: another kind. */
static int subtitle_kind(enum AVCodecID id) {
    switch (id) {
        case AV_CODEC_ID_SUBRIP: case AV_CODEC_ID_TEXT: case AV_CODEC_ID_WEBVTT: case AV_CODEC_ID_ASS: case AV_CODEC_ID_SSA: case AV_CODEC_ID_MOV_TEXT: return 1;
        case AV_CODEC_ID_HDMV_PGS_SUBTITLE: case AV_CODEC_ID_DVD_SUBTITLE: return 2;
        default: return 0;
    }
}

/* How many pictures this packet of a Blu-ray subtitle puts on the screen; -1: it does not say. */
static int pictures(const uint8_t *b, int n) {
    while (n >= 3) {
        int len = b[1] << 8 | b[2];
        if (len > n - 3) return -1;
        if (b[0] == 0x16 && len >= 11) return b[3 + 10];
        b += 3 + len;
        n -= 3 + len;
    }
    return -1;
}

/* The lines of the next [packets] packets of [stream]; 0: the file has ended. */
static int lines_read(Film *m, int stream, int packets, Bytes *o) {
    if (stream < 0 || stream >= (int) m->f->nb_streams || m->ended) return 0;
    enum AVCodecID id = m->f->streams[stream]->codecpar->codec_id;
    if (!subtitle_kind(id)) return 0;
    only(m, stream);
    for (int k = 0; k < packets; k++) {
        if (ff.av_read_frame(m->f, m->p) < 0) {
            if (m->shown >= 0) put_line(o, m->shown, m->shown + 3000000, NULL, 0);
            m->ended = 1;
            return 1;
        }
        AVPacket *p = m->p;
        if (p->stream_index == stream && p->pts != AV_NOPTS_VALUE && p->size >= 0) {
            int64_t from = micro(m, stream, p->pts), to = p->duration > 0 ? micro(m, stream, p->pts + p->duration) : from + 2000000;
            const uint8_t *t = p->data;
            int n = p->size;
            if (id == AV_CODEC_ID_HDMV_PGS_SUBTITLE) {
                int c = pictures(t, n);
                if (c >= 0) {
                    if (m->shown >= 0) put_line(o, m->shown, from, NULL, 0);
                    m->shown = c > 0 ? from : -1;
                }
            } else if (id == AV_CODEC_ID_DVD_SUBTITLE) {
                put_line(o, from, to, NULL, 0);
            } else {
                if (id == AV_CODEC_ID_MOV_TEXT) {
                    /* how long its words are, its words, and their looks: all of it is given (TimedText) */
                    int len = n >= 2 ? t[0] << 8 | t[1] : 0;
                    if (len == 0 || len > n - 2) n = 0;
                } else {
                    /* in a file: number, layer, style, name, three margins, effect, then the text */
                    if (id == AV_CODEC_ID_ASS || id == AV_CODEC_ID_SSA) for (int c = 0; c < 8 && n > 0; t++, n--) c += *t == ',';
                    while (n > 0 && t[n - 1] == 0) n--;
                }
                if (n > 0) put_line(o, from, to, t, n);
            }
        }
        ff.av_packet_unref(p);
    }
    return 1;
}

static const char *tag(AVStream *s, const char *key) {
    AVDictionaryEntry *e = ff.av_dict_get(s->metadata, key, NULL, 0);
    return e && e->value ? e->value : "";
}

static void put_text(Bytes *o, const char *t) {
    for (; *t; t++) { char c = *t == '\t' || *t == '\n' || *t == '\r' ? ' ' : *t; put(o, &c, 1); }
}

/* A line for each stream the app can use: its number, kind (sound, written, pictures), codec, language, title, channels, marks. */
static void tracks(Film *m, Bytes *o) {
    for (unsigned k = 0; k < m->f->nb_streams; k++) {
        AVStream *s = m->f->streams[k];
        AVCodecParameters *q = s->codecpar;
        const char *kind = q->codec_type == AVMEDIA_TYPE_AUDIO ? "sound" : q->codec_type == AVMEDIA_TYPE_SUBTITLE && subtitle_kind(q->codec_id) ? subtitle_kind(q->codec_id) == 1 ? "written" : "pictures" : NULL;
        if (!kind) continue;
        char b[64];
        int n = snprintf(b, sizeof b, "%u\t%s\t", k, kind);
        put(o, b, (size_t) n);
        put_text(o, ff.avcodec_get_name(q->codec_id));
        put(o, "\t", 1);
        put_text(o, tag(s, "language"));
        put(o, "\t", 1);
        put_text(o, tag(s, "title"));
        n = snprintf(b, sizeof b, "\t%d\t%s%s%s%s\n", q->ch_layout.nb_channels, s->disposition & AV_DISPOSITION_DEFAULT ? "d" : "", s->disposition & AV_DISPOSITION_FORCED ? "f" : "",
            s->disposition & AV_DISPOSITION_HEARING_IMPAIRED ? "h" : "", s->disposition & AV_DISPOSITION_COMMENT ? "c" : "");
        put(o, b, (size_t) n);
    }
}

/* How long the film is, in milliseconds; 0: the file does not say. */
static int64_t length(Film *m) {
    return m->f->duration > 0 ? m->f->duration / 1000 : 0;
}

/* How much of the file has been read, of 1000. */
static int done(Film *m) {
    return m->size > 0 ? (int) (m->at * 1000.0 / m->size) : 0;
}

/* ------------------------------------------------------------------------------------------ its picture */
#include "video.h"

#ifndef FILM_ALONE
/* ------------------------------------------------------------------------------------------ Java */
#include <jni.h>
#define J(type, name) JNIEXPORT type JNICALL Java_com_abdulrahman_hardsubocr_core_Film_##name

static jbyteArray given(JNIEnv *e, Bytes *o) {
    jbyteArray a = o->bad ? NULL : (*e)->NewByteArray(e, (jsize) o->n);
    if (a && o->n) (*e)->SetByteArrayRegion(e, a, 0, (jsize) o->n, (const jbyte *) o->b);
    free(o->b);
    return a;
}

J(jboolean, nativeUsable)(JNIEnv *e, jclass k) { return usable() ? JNI_TRUE : JNI_FALSE; }
J(jlong, nativeOpen)(JNIEnv *e, jclass k, jint fd, jboolean picture) { return (jlong) (intptr_t) film_open(fd, picture); }
J(void, nativeClose)(JNIEnv *e, jclass k, jlong h) { film_close((Film *) (intptr_t) h); }
J(jlong, nativeLength)(JNIEnv *e, jclass k, jlong h) { return h ? length((Film *) (intptr_t) h) : 0; }
J(jint, nativeDone)(JNIEnv *e, jclass k, jlong h) { return h ? done((Film *) (intptr_t) h) : 0; }

J(jbyteArray, nativeTracks)(JNIEnv *e, jclass k, jlong h) {
    Bytes o = {0};
    if (h) tracks((Film *) (intptr_t) h, &o);
    return given(e, &o);
}

J(jint, nativeSound)(JNIEnv *e, jclass k, jlong h, jint stream) { return h ? sound_open((Film *) (intptr_t) h, stream) : -1; }

J(jint, nativeRead)(JNIEnv *e, jclass k, jlong h, jfloatArray to) {
    if (!h || !to) return -1;
    jsize n = (*e)->GetArrayLength(e, to);
    float *b = malloc(sizeof(float) * (size_t) (n > 0 ? n : 1));
    if (!b) return -1;
    int had = sound_read((Film *) (intptr_t) h, b, n);
    if (had > 0) (*e)->SetFloatArrayRegion(e, to, 0, had, b);
    free(b);
    return had;
}

J(jbyteArray, nativeLines)(JNIEnv *e, jclass k, jlong h, jint stream, jint packets) {
    Bytes o = {0};
    if (!h || !lines_read((Film *) (intptr_t) h, stream, packets, &o)) { free(o.b); return NULL; }
    return given(e, &o);
}

/* ---- its picture */
#define FILM Film *m = (Film *) (intptr_t) h
J(jbyteArray, nativeFacts)(JNIEnv *e, jclass k, jlong h) {
    Bytes o = {0};
    if (h) video_facts((Film *) (intptr_t) h, &o);
    return given(e, &o);
}

J(jint, nativeTimes)(JNIEnv *e, jclass k, jlong h, jlong from, jlongArray to, jint ms) {
    if (!h || !to) return 0;
    jsize n = (*e)->GetArrayLength(e, to);
    int64_t *t = malloc(sizeof(int64_t) * (size_t) (n > 0 ? n : 1));
    if (!t) return 0;
    int had = video_times((Film *) (intptr_t) h, from, t, n, ms);
    if (had > 0) (*e)->SetLongArrayRegion(e, to, 0, had, (const jlong *) t);
    free(t);
    return had;
}

J(jint, nativeVideo)(JNIEnv *e, jclass k, jlong h, jint threads) { FILM; return m ? video_open(m, threads) : -1; }
/* The next frame's time; the lowest number there is at the end, the one after it when there is nothing yet. */
J(jlong, nativeNext)(JNIEnv *e, jclass k, jlong h) {
    FILM;
    int r = m && m->v ? video_next(m) : 0;
    return r > 0 ? (jlong) m->v->us : r < 0 ? INT64_MIN + 1 : INT64_MIN;
}
J(jint, nativeGo)(JNIEnv *e, jclass k, jlong h, jlong us) { FILM; return m && m->v ? video_go(m, us) : -1; }
/* Width and height of the frame in hand. */
J(jlong, nativeSize)(JNIEnv *e, jclass k, jlong h) { FILM; return m && m->v ? (jlong) m->v->now->width << 32 | (jlong) m->v->now->height : 0; }

/* The frame in hand into [to]: three planes of eight bits, 4:2:0; or, [small], one of two bytes a point for the screen. [past]: the one given before it (not small). */
J(jboolean, nativeTake)(JNIEnv *e, jclass k, jlong h, jobject to, jint wide, jint high, jboolean small, jboolean past) {
    FILM;
    if (!m || !m->v || !to || wide < 2 || high < 2) return JNI_FALSE;
    uint8_t *b = (*e)->GetDirectBufferAddress(e, to);
    int64_t room = (*e)->GetDirectBufferCapacity(e, to);
    int64_t need = small ? (int64_t) wide * high * 2 : (int64_t) wide * high + 2 * (int64_t) ((wide + 1) / 2) * ((high + 1) / 2);
    if (!b || room < need) return JNI_FALSE;
    return (small ? video_small(m, b, wide, high) : video_take(m, b, wide, high, past)) == 0;
}
#else
/* ------------------------------------------------------------------------------------------ by itself, for trying it */
#include <fcntl.h>
#include <stdio.h>
/* film FILE [sound N | lines N | video [GO [COUNT]] | video times [N] | region W H X Y TIMES] */
int main(int c, char **v) {
    int fd = open(v[1], O_RDONLY);
    int picture = c > 2 && (!strcmp(v[2], "video") || !strcmp(v[2], "region"));
    Film *m = film_open(fd, picture);
    if (!m) { fprintf(stderr, "cannot be opened (libraries: %d)\n", usable()); return 1; }
    Bytes o = {0};
    if (picture) {
        video_facts(m, &o);
        fprintf(stderr, "%.*s\t%lld ms\n", (int) o.n, (const char *) o.b, (long long) length(m));
        if (c > 3 && !strcmp(v[3], "times")) {
            static int64_t t[4000];
            int n = video_times(m, 0, t, c > 4 && atoi(v[4]) < 4000 ? atoi(v[4]) : 4000, 5000);
            for (int k = 0; k < n; k++) printf("%lld\n", (long long) t[k]);
            free(o.b);
            return 0;
        }
        int e = video_open(m, 4), region = !strcmp(v[2], "region");
        if (e < 0) { fprintf(stderr, "video: %d\n", e); return 2; }
        fprintf(stderr, "by place %d, deep %d\n", m->v->by_place, m->v->deep);
        if (!region && c > 3) fprintf(stderr, "gone to: %d\n", video_go(m, atoll(v[3])));
        int w = m->v->now->width, h = m->v->now->height, x0 = 0, y0 = 0, rw = w, rh = h;
        if (region) { rw = atoi(v[3]); rh = atoi(v[4]); x0 = atoi(v[5]); y0 = atoi(v[6]); }
        FILE *times = region ? fopen(v[7], "w") : NULL;
        uint8_t *b = malloc((size_t) w * h * 3 / 2 + 4 * (size_t) (w + h));
        int cw = (w + 1) / 2, ch = (h + 1) / 2;
        long n = 0;
        while ((e = video_next(m)) != 0) {
            if (e < 0) continue;
            if (video_take(m, b, w, h, 0) < 0) { fprintf(stderr, "no picture\n"); return 3; }
            if (region) {
                fprintf(times, "%lld\n", (long long) m->v->us);
                for (int y = 0; y < rh; y++) fwrite(b + (size_t) (y0 + y) * w + x0, 1, (size_t) rw, stdout);
                for (int p = 0; p < 2; p++) for (int y = 0; y < rh / 2; y++) fwrite(b + (size_t) w * h + (size_t) p * cw * ch + (size_t) (y0 / 2 + y) * cw + x0 / 2, 1, (size_t) rw / 2, stdout);
            } else {
                /* the number a test film has written in it: sixteen squares, bright for one, along its top */
                int k = 0, side = w / 16;
                for (int i = 0; i < 16; i++) k = k << 1 | (b[(size_t) (side / 2) * w + side * i + side / 2] > 126);
                printf("%lld\t%d\t%d\n", (long long) m->v->us, k, m->v->now->pict_type);
                if (c > 4 && n + 1 >= atol(v[4])) break;
            }
            n++;
        }
        if (times) fclose(times);
        fprintf(stderr, "%ld frames\n", n);
        free(b);
    } else if (c < 4) { tracks(m, &o); fwrite(o.b, 1, o.n, stdout); fprintf(stderr, "%lld ms\n", (long long) length(m)); }
    else if (!strcmp(v[2], "sound")) {
        int e = sound_open(m, atoi(v[3])), n;
        if (e < 0) { fprintf(stderr, "sound: %d\n", e); return 2; }
        static float b[16000];
        while ((n = sound_read(m, b, 16000)) > 0) fwrite(b, 4, (size_t) n, stdout);
    } else {
        while (lines_read(m, atoi(v[3]), 500, &o)) ;
        for (size_t k = 0; k + 12 <= o.n;) {
            int32_t x[3];
            memcpy(x, o.b + k, 12);
            printf("%d\t%d\t%.*s\n", x[0], x[1], x[2], (const char *) o.b + k + 12);
            k += 12 + (size_t) x[2];
        }
    }
    free(o.b);
    film_close(m);
    close(fd);
    return 0;
}
#endif
