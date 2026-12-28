/*
 * A film's picture (3.0.58): its frames one after another, each with the time players show it at. For the films the phone's own
 * reader does not open, or has no decoder for: AVI (XviD, DivX, MS-MPEG-4), WMV, RealMedia, FLV, MPEG, OGM, ten-bit H.264.
 * Part of film.c.
 *
 * The time of a frame. MP4, Matroska, MPEG and RealMedia write it beside each one. An AVI writes none, nor does what was made
 * after it (OGM, the «VfW» video of old Matroska files, most of ASF): a packet has only its place, one after another as they go
 * into the decoder. Frames that lean on a later one (B) come out of it in another order than they went in, and the first shown
 * has the first place, the second the second, and so on. A place of nothing is no frame's: an empty packet, and an MPEG-4 frame
 * that is «not coded», both mean that the one before stays. And two frames in one packet («packed», as DivX wrote them) have the
 * place of the packet and that of the empty one after it. In ASF the times of such a film are when its frames are decoded, and the
 * first is shown at the second of them: so FFmpeg writes them, and players show them.
 */
#include <libavutil/pixfmt.h>
#include <libswscale/swscale.h>
#include <stdio.h>
#include <time.h>

/* Packets and places remembered: more than any decoder has in it at once. */
#define KEPT 1024
#define NO_TIME INT64_MIN

struct Video {
    int stream;
    AVCodecContext *c;
    /* the frame in hand, the one that came out after it, and the one given before it ([gave]: the one in hand has been given) */
    AVFrame *now, *next, *past;
    int held, looked, ahead, again, gave;
    int flushed, bad;
    int64_t us, last, begins;
    /* after a jump: nothing is given before the first whole frame */
    int whole, waited;
    /* the file tells places, not times; and the decoder puts frames in order over more than the one that follows (H.264, HEVC) */
    int by_place, deep, asf;
    int64_t sent, places, given;
    int64_t place_of[KEPT];     /* of a packet: its place, -1 where no frame comes out of it */
    int64_t time_of[KEPT];      /* of a place */
    int mpeg4, owed, bits;
    struct SwsContext *plain, *little;
};

static void video_close(Film *m) {
    struct Video *v = m->v;
    if (!v) return;
    if (v->c) ff.avcodec_free_context(&v->c);
    if (v->now) ff.av_frame_free(&v->now);
    if (v->next) ff.av_frame_free(&v->next);
    if (v->past) ff.av_frame_free(&v->past);
    if (v->plain) ff.sws_freeContext(v->plain);
    if (v->little) ff.sws_freeContext(v->little);
    free(v);
    m->v = NULL;
}

/* ------------------------------------------------------------------------------------------ MPEG-4's own marks */

typedef struct { const uint8_t *b; int n, at; } Bits;
static unsigned take_bits(Bits *g, int n) {
    unsigned v = 0;
    while (n-- > 0) { int k = g->at >> 3; v = v << 1 | (k < g->n ? (unsigned) (g->b[k] >> (7 - (g->at & 7))) & 1u : 0u); g->at++; }
    return v;
}

/* How many bits a frame's time has in this video: said once, at its head. */
static void layer(struct Video *v, const uint8_t *b, int n) {
    Bits g = {b, n, 0};
    unsigned version = 1;
    take_bits(&g, 1 + 8);
    if (take_bits(&g, 1)) { version = take_bits(&g, 4); take_bits(&g, 3); }
    if (take_bits(&g, 4) == 15) take_bits(&g, 16);
    if (take_bits(&g, 1)) { take_bits(&g, 2 + 1); if (take_bits(&g, 1)) take_bits(&g, 15 + 1 + 15 + 1 + 15 + 1 + 3 + 11 + 1 + 15 + 1); }
    unsigned shape = take_bits(&g, 2);
    if (shape == 3 && version != 1) take_bits(&g, 4);
    take_bits(&g, 1);
    unsigned ticks = take_bits(&g, 16);
    if (ticks < 1 || g.at > n * 8) return;
    int k = 1;
    while (ticks > 1u << k) k++;
    v->bits = k;
}

/* A frame that is only said to be the same as the one before it. It has no more than its head. */
static int not_coded(const struct Video *v, const uint8_t *b, int n) {
    if (!v->bits || n > 28) return 0;
    Bits g = {b, n, 0};
    take_bits(&g, 2);
    for (int k = 0; take_bits(&g, 1); k++) if (k > 60) return 0;
    take_bits(&g, 1 + v->bits + 1);
    return g.at < n * 8 && !take_bits(&g, 1);
}

/* How many frames are in a packet of MPEG-4: two where they are «packed», none in one that says «the same again». */
static int frames_in(struct Video *v, const uint8_t *b, int n) {
    int seen = 0, coded = 0;
    for (int i = 0; i + 4 < n;) {
        if (b[i + 2] > 1) { i += 3; continue; }
        if (b[i] || b[i + 1] || b[i + 2] != 1) { i++; continue; }
        if (b[i + 3] >= 0x20 && b[i + 3] <= 0x2F) layer(v, b + i + 4, n - i - 4);
        else if (b[i + 3] == 0xB6) { seen++; coded += !not_coded(v, b + i + 4, n - i - 4); }
        i += 4;
    }
    return seen ? coded : 1;
}

/* ------------------------------------------------------------------------------------------ frames and their times */

/* The film's picture stream: the first one that is a video, not a cover; -1: there is none. */
static int video_stream(Film *m) {
    for (unsigned k = 0; k < m->f->nb_streams; k++) {
        AVStream *s = m->f->streams[k];
        if (s->codecpar->codec_type == AVMEDIA_TYPE_VIDEO && !(s->disposition & (AV_DISPOSITION_ATTACHED_PIC | AV_DISPOSITION_TIMED_THUMBNAILS))) return (int) k;
    }
    return -1;
}

static int named(Film *m, const char *what) { return m->f->iformat && m->f->iformat->name && strstr(m->f->iformat->name, what) != NULL; }

/* A file of a kind that may tell only the place of a frame, for this picture: every AVI; ASF; the «VfW» video of a Matroska file (it has the four letters of
 * its codec, as an AVI has); and in an Ogg one the codecs that are not its own (OGM). */
static int only_places(Film *m) {
    int k = video_stream(m);
    if (k < 0) return 0;
    const AVCodecParameters *q = m->f->streams[k]->codecpar;
    if (named(m, "ogg")) return q->codec_id != AV_CODEC_ID_THEORA && q->codec_id != AV_CODEC_ID_VP8 && q->codec_id != AV_CODEC_ID_DIRAC;
    return named(m, "avi") || named(m, "asf") || (named(m, "matroska") && q->codec_tag != 0);
}

/* A packet goes into the decoder; its place is written down. */
static void give(Film *m, AVPacket *p) {
    struct Video *v = m->v;
    int64_t n = v->sent++, t = p->pts != AV_NOPTS_VALUE && p->dts == AV_NOPTS_VALUE ? p->pts : p->dts;
    v->place_of[n % KEPT] = -1;
    if (v->by_place && t != AV_NOPTS_VALUE) {
        int comes = 1;
        if (v->mpeg4) {
            v->owed += frames_in(v, p->data, p->size);
            comes = v->owed > 0;
            if (comes) v->owed--;
            if (v->owed > 1) v->owed = 1;
        }
        if (comes) {
            /* (Matroska may have a B frame's own time there: they are put in order as they come) */
            int64_t us = micro(m, v->stream, t), k = v->places++;
            v->place_of[n % KEPT] = k;
            for (; k > v->given && k > 0 && v->places - k < KEPT / 2 && v->time_of[(k - 1) % KEPT] > us; k--) v->time_of[k % KEPT] = v->time_of[(k - 1) % KEPT];
            v->time_of[k % KEPT] = us;
        }
    }
    p->opaque = (void *) (intptr_t) (n + 1);
    ff.avcodec_send_packet(v->c, p);
}

/* The next frame out of the decoder into [f]: 1; 0: there is none left; -1: none yet, for long. */
static int pull(Film *m, AVFrame *f) {
    struct Video *v = m->v;
    for (int k = 0; k < 600; k++) {
        int e = ff.avcodec_receive_frame(v->c, f);
        if (e >= 0) return 1;
        if (e == AVERROR_EOF) return 0;
        /* (a broken frame is passed over) */
        if (e != AVERROR(EAGAIN)) { if (v->flushed && ++v->bad > 64) return 0; continue; }
        if (v->flushed) return 0;
        e = ff.av_read_frame(m->f, m->p);
        if (e < 0) {
            /* a place in the file that cannot be read is gone past; the end, or a file cut short: what the decoder still holds */
            if (e != AVERROR_EOF && ++v->bad < 64) continue;
            v->flushed = 1;
            ff.avcodec_send_packet(v->c, NULL);
            continue;
        }
        if (m->p->stream_index == v->stream && m->p->size > 0) give(m, m->p);
        ff.av_packet_unref(m->p);
    }
    return -1;
}

static int64_t place(const struct Video *v, const AVFrame *f) {
    int64_t n = (int64_t) (intptr_t) f->opaque - 1;
    return n < 0 || n < v->sent - KEPT ? -1 : v->place_of[n % KEPT];
}

static int leans(const AVFrame *f) { return f->pict_type == AV_PICTURE_TYPE_B || f->pict_type == AV_PICTURE_TYPE_BI; }

/* The time [f] is shown at; [g] came out after it (null: nothing did). NO_TIME: it is not to be shown. */
static int64_t when(Film *m, const AVFrame *f, const AVFrame *g) {
    struct Video *v = m->v;
    if (!v->by_place) {
        int64_t t = f->best_effort_timestamp;
        if (t != AV_NOPTS_VALUE) return micro(m, v->stream, t);
        AVRational r = m->f->streams[v->stream]->avg_frame_rate;
        return v->last == NO_TIME ? 0 : v->last + (r.num > 0 && r.den > 0 ? 1000000LL * r.den / r.num : 40000);
    }
    int64_t own = place(v, f), at;
    if (v->deep) {
        /* the next place there is; one so far back that the decoder cannot have held this frame for it was a broken frame's */
        int64_t low = own - v->c->has_b_frames;
        at = v->given > low ? v->given : low;
    } else if (!g) at = v->places - 1;
    else if (own < 0) return NO_TIME;
    else if (leans(f)) at = own - 1;
    else {
        /* one that others lean on is shown after those that lean on it: in the place before the next such one's */
        int64_t then = place(v, g);
        if (then < 0) return NO_TIME;
        at = then - (leans(g) ? 2 : 1);
    }
    if (v->asf && v->c->has_b_frames && !v->deep) at++;
    if (at == v->places && at > 1 && v->asf) { v->given = at + 1; return 2 * v->time_of[(at - 1) % KEPT] - v->time_of[(at - 2) % KEPT]; }
    if (at < v->given || at >= v->places || at < v->places - KEPT) return NO_TIME;
    v->given = at + 1;
    return v->time_of[at % KEPT];
}

/* The next frame, in v->now with its time in v->us: 1; 0: the film has ended; -1: nothing yet, ask again. */
static int video_next(Film *m) {
    struct Video *v = m->v;
    if (v->again) { v->again = 0; v->gave = 1; return 1; }
    if (v->gave) {
        AVFrame *f = v->past; v->past = v->now; v->now = f;
        ff.av_frame_unref(v->now);
        v->gave = 0;
    }
    for (;;) {
        if (!v->held) {
            if (!v->ahead) { int e = pull(m, v->next); if (e <= 0) return e; }
            AVFrame *f = v->now; v->now = v->next; v->next = f;
            ff.av_frame_unref(v->next);
            v->ahead = v->looked = 0;
            v->held = 1;
        }
        if (v->by_place && !v->deep && !v->looked) {
            int e = pull(m, v->next);
            if (e < 0) return -1;
            v->ahead = e;
            v->looked = 1;
        }
        int64_t us = when(m, v->now, v->ahead ? v->next : NULL);
        v->held = 0;
        if (us == NO_TIME || (us <= v->last && v->last != NO_TIME)) continue;
        if (v->whole) {
            /* gone to: what is shown before the first whole frame leans on frames that are not here */
            if (!(v->now->flags & AV_FRAME_FLAG_KEY) && v->now->pict_type != AV_PICTURE_TYPE_I && v->now->pict_type != AV_PICTURE_TYPE_NONE && ++v->waited < 300) continue;
            v->whole = 0;
        }
        v->last = v->us = us;
        v->gave = 1;
        return 1;
    }
}

/* All that is under way is let go of: the next packet is the first. */
static void afresh(struct Video *v) {
    v->held = v->looked = v->ahead = v->again = v->gave = v->flushed = v->bad = v->waited = v->owed = 0;
    v->sent = v->places = v->given = 0;
    v->last = NO_TIME;
    ff.av_frame_unref(v->now);
    ff.av_frame_unref(v->next);
    ff.av_frame_unref(v->past);
}

static int first_frame(Film *m) {
    int e = -1;
    for (int k = 0; k < 40 && e < 0; k++) e = video_next(m);
    return e;
}

/* Opens the picture; [threads] for the decoder. 0: its first frame is in hand. */
static int video_open(Film *m, int threads) {
    if (m->v) return -1;
    int stream = video_stream(m);
    if (stream < 0) return -2;
    AVStream *s = m->f->streams[stream];
    AVCodecParameters *q = s->codecpar;
    const AVCodec *d = ff.avcodec_find_decoder(q->codec_id);
    if (!d) return -3;
    struct Video *v = m->v = calloc(1, sizeof *v);
    if (!v) return -4;
    v->stream = stream;
    v->c = ff.avcodec_alloc_context3(d);
    v->now = ff.av_frame_alloc();
    v->next = ff.av_frame_alloc();
    v->past = ff.av_frame_alloc();
    if (!v->c || !v->now || !v->next || !v->past || ff.avcodec_parameters_to_context(v->c, q) < 0) { video_close(m); return -4; }
    v->c->pkt_timebase = s->time_base;
    v->c->flags |= AV_CODEC_FLAG_COPY_OPAQUE | AV_CODEC_FLAG_OUTPUT_CORRUPT;
    v->c->thread_count = threads < 1 ? 1 : threads;
    v->c->thread_type = FF_THREAD_FRAME | FF_THREAD_SLICE;
    if (ff.avcodec_open2(v->c, d, NULL) < 0) { video_close(m); return -5; }
    v->deep = q->codec_id == AV_CODEC_ID_H264 || q->codec_id == AV_CODEC_ID_HEVC;
    v->mpeg4 = q->codec_id == AV_CODEC_ID_MPEG4;
    if (v->mpeg4 && q->extradata_size > 4) frames_in(v, q->extradata, q->extradata_size);
    v->by_place = m->raw && (named(m, "avi") || named(m, "ogg"));
    v->asf = named(m, "asf");
    only(m, stream);
    if (m->raw && !v->by_place) {
        /* as this file has it: its first packets tell whether they have times of their own */
        for (int k = 0; k < 4000 && ff.av_read_frame(m->f, m->p) >= 0; k++) {
            int ours = m->p->stream_index == stream && m->p->size > 0;
            if (ours) v->by_place = m->p->pts == AV_NOPTS_VALUE && m->p->dts != AV_NOPTS_VALUE;
            ff.av_packet_unref(m->p);
            if (ours) break;
        }
        if (ff.av_seek_frame(m->f, stream, s->start_time != AV_NOPTS_VALUE ? s->start_time : 0, AVSEEK_FLAG_BACKWARD) < 0) { video_close(m); return -6; }
    }
    afresh(v);
    int e = first_frame(m);
    if (e <= 0) { video_close(m); return -7; }
    v->begins = v->us;
    v->again = 1;
    return 0;
}

/* To the last whole frame shown at [us] or before it, which is then the next one: 1 when it is the film's first, 0 when it is another; -1: it cannot be gone to. */
static int video_go(Film *m, int64_t us) {
    struct Video *v = m->v;
    AVStream *s = m->f->streams[v->stream];
    int64_t back = 0;
    for (int k = 0; k < 7; k++) {
        int64_t to = us - back;
        int start = to <= v->begins || k == 6;
        if (start) to = v->begins;
        int64_t t = (int64_t) floor((double) (to + m->zero) / 1e6 * s->time_base.den / s->time_base.num + 1e-6);
        /* (the start of a film without an index is its first byte) */
        for (int bytes = 0; bytes <= start; bytes++) {
            int e = bytes ? ff.av_seek_frame(m->f, -1, 0, AVSEEK_FLAG_BYTE) : ff.av_seek_frame(m->f, v->stream, t, AVSEEK_FLAG_BACKWARD);
            if (e < 0) continue;
            ff.avcodec_flush_buffers(v->c);
            afresh(v);
            v->whole = !bytes;
            /* what the index calls a key frame may be shown later than the time asked for: the one before it, then */
            if (first_frame(m) > 0 && (v->us <= us || (start && v->us <= v->begins))) { v->again = 1; return v->us <= v->begins; }
        }
        if (start) return -1;
        back = back ? back * 3 : 1500000;
    }
    return -1;
}

/* The times of the frames that follow [from], as the file has them, nothing decoded: how many are in [out]. Not longer than [ms]. */
static int video_times(Film *m, int64_t from, int64_t *out, int n, int ms) {
    int stream = video_stream(m), had = 0;
    if (stream < 0) return 0;
    AVStream *s = m->f->streams[stream];
    only(m, stream);
    if (from > 0 && ff.av_seek_frame(m->f, stream, (int64_t) ((double) (from + m->zero) / 1e6 * s->time_base.den / s->time_base.num), AVSEEK_FLAG_BACKWARD) < 0) return 0;
    struct timespec a, b;
    clock_gettime(CLOCK_MONOTONIC, &a);
    for (int k = 0; had < n && k < n * 64; k++) {
        if (ff.av_read_frame(m->f, m->p) < 0) break;
        AVPacket *p = m->p;
        int64_t t = p->pts != AV_NOPTS_VALUE ? p->pts : p->dts;
        if (p->stream_index == stream && p->size > 0 && t != AV_NOPTS_VALUE) out[had++] = micro(m, stream, t);
        ff.av_packet_unref(p);
        clock_gettime(CLOCK_MONOTONIC, &b);
        if ((b.tv_sec - a.tv_sec) * 1000 + (b.tv_nsec - a.tv_nsec) / 1000000 > ms) break;
    }
    return had;
}

/* ------------------------------------------------------------------------------------------ the picture itself */

static void rows(uint8_t *to, int w, int h, const uint8_t *from, ptrdiff_t step) {
    for (int y = 0; y < h; y++) memcpy(to + (size_t) y * w, from + y * step, (size_t) w);
}

/* The upper eight of [8 + down] bits, as the phone's own ten-bit frames are read. */
static void rows_deep(uint8_t *to, int w, int h, const uint8_t *from, ptrdiff_t step, int down) {
    for (int y = 0; y < h; y++) {
        const uint16_t *s = (const uint16_t *) (from + y * step);
        uint8_t *d = to + (size_t) y * w;
        for (int x = 0; x < w; x++) d[x] = (uint8_t) (s[x] >> down);
    }
}

static int bright(const AVFrame *f) {
    return f->color_range == AVCOL_RANGE_JPEG || f->format == AV_PIX_FMT_YUVJ420P || f->format == AV_PIX_FMT_YUVJ422P || f->format == AV_PIX_FMT_YUVJ444P || f->format == AV_PIX_FMT_YUVJ440P;
}

/* What the colours are: as the file says, or as players take a picture of this size when it does not. */
static int matrix(const AVFrame *f) {
    int c = f->colorspace;
    if (c == AVCOL_SPC_UNSPECIFIED || c == AVCOL_SPC_RGB || c == AVCOL_SPC_RESERVED) return f->width >= 1280 || f->height > 576 ? SWS_CS_ITU709 : SWS_CS_ITU601;
    return c;
}

/* The frame in hand, or ([past]) the one given before it, as [w] by [h] of 4:2:0, eight bits, its three planes one after the other in [to]. */
static int video_take(Film *m, uint8_t *to, int w, int h, int past) {
    struct Video *v = m->v;
    AVFrame *f = past ? v->past : v->now;
    int cw = (w + 1) / 2, ch = (h + 1) / 2, down = -1;
    uint8_t *u = to + (size_t) w * h, *x = u + (size_t) cw * ch;
    if (!f->data[0]) return -1;
    if (f->width == w && f->height == h) switch (f->format) {
        case AV_PIX_FMT_YUV420P: case AV_PIX_FMT_YUVJ420P: down = 0; break;
        case AV_PIX_FMT_YUV420P9LE: down = 1; break;
        case AV_PIX_FMT_YUV420P10LE: down = 2; break;
        case AV_PIX_FMT_YUV420P12LE: down = 4; break;
        default: break;
    }
    if (down == 0) {
        rows(to, w, h, f->data[0], f->linesize[0]);
        rows(u, cw, ch, f->data[1], f->linesize[1]);
        rows(x, cw, ch, f->data[2], f->linesize[2]);
        return 0;
    }
    if (down > 0) {
        rows_deep(to, w, h, f->data[0], f->linesize[0], down);
        rows_deep(u, cw, ch, f->data[1], f->linesize[1], down);
        rows_deep(x, cw, ch, f->data[2], f->linesize[2], down);
        return 0;
    }
    v->plain = ff.sws_getCachedContext(v->plain, f->width, f->height, f->format, w, h, AV_PIX_FMT_YUV420P, SWS_BICUBIC | SWS_ACCURATE_RND | SWS_FULL_CHR_H_INP, NULL, NULL, NULL);
    if (!v->plain) return -1;
    const int *c = ff.sws_getCoefficients(matrix(f));
    ff.sws_setColorspaceDetails(v->plain, c, bright(f), c, 0, 0, 1 << 16, 1 << 16);
    uint8_t *d[4] = {to, u, x, NULL};
    int step[4] = {w, cw, cw, 0};
    return ff.sws_scale(v->plain, (const uint8_t *const *) f->data, f->linesize, 0, f->height, d, step) > 0 ? 0 : -1;
}

/* The frame in hand made [w] by [h], two bytes a point (5, 6 and 5 bits), for the screen. */
static int video_small(Film *m, uint8_t *to, int w, int h) {
    struct Video *v = m->v;
    AVFrame *f = v->now;
    if (!f->data[0]) return -1;
    v->little = ff.sws_getCachedContext(v->little, f->width, f->height, f->format, w, h, AV_PIX_FMT_RGB565LE, (w < f->width ? SWS_AREA : SWS_BICUBIC) | SWS_ACCURATE_RND, NULL, NULL, NULL);
    if (!v->little) return -1;
    ff.sws_setColorspaceDetails(v->little, ff.sws_getCoefficients(matrix(f)), bright(f), ff.sws_getCoefficients(SWS_CS_DEFAULT), 1, 0, 1 << 16, 1 << 16);
    uint8_t *d[4] = {to, NULL, NULL, NULL};
    int step[4] = {w * 2, 0, 0, 0};
    return ff.sws_scale(v->little, (const uint8_t *const *) f->data, f->linesize, 0, f->height, d, step) > 0 ? 0 : -1;
}

/* ------------------------------------------------------------------------------------------ what the file says of it */

/* Where the picture ends, as an AVI has it at its head, with the chunks of nothing after its last frame; 0: nothing says it, or
 * the file is cut short (it has no index then). */
static int64_t video_ends(Film *m, int k) {
    AVStream *s = m->f->streams[k];
    int n = named(m, "avi") ? ff.avformat_index_get_entries_count(s) : 0;
    const AVIndexEntry *last = n > 0 ? ff.avformat_index_get_entry(s, n - 1) : NULL;
    if (!last || last->timestamp == AV_NOPTS_VALUE) return 0;
    return micro(m, k, s->duration != AV_NOPTS_VALUE && s->duration > last->timestamp ? s->duration : last->timestamp + 1);
}

/* codec, its four letters, width, height, frames (number, seconds), profile, bits a colour, transfer, turned, container, end. */
static void video_facts(Film *m, Bytes *o) {
    int k = video_stream(m);
    if (k < 0) return;
    AVStream *s = m->f->streams[k];
    AVCodecParameters *q = s->codecpar;
    AVRational r = s->avg_frame_rate.num > 0 && s->avg_frame_rate.den > 0 ? s->avg_frame_rate : s->r_frame_rate;
    char b[200], four[5] = "";
    for (int i = 0; i < 4; i++) { int c = q->codec_tag >> (8 * i) & 255; four[i] = (char) (c > 32 && c < 127 ? c : 0); if (!four[i]) break; }
    int turned = 0;
    for (int i = 0; i < q->nb_coded_side_data; i++) {
        const AVPacketSideData *d = &q->coded_side_data[i];
        if (d->type != AV_PKT_DATA_DISPLAYMATRIX || d->size < 36) continue;
        int32_t x[9];
        memcpy(x, d->data, sizeof x);
        double by = atan2((double) x[1], (double) x[0]) * 180 / M_PI;
        turned = ((int) lround(by / 90) * 90 % 360 + 360) % 360;
    }
    int n = snprintf(b, sizeof b, "%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%s\t%lld", ff.avcodec_get_name(q->codec_id), four, q->width, q->height, r.num, r.den, q->profile,
        q->format == AV_PIX_FMT_YUV420P10LE || q->format == AV_PIX_FMT_YUV422P10LE || q->format == AV_PIX_FMT_YUV444P10LE ? 10 : 8, q->color_trc, turned, m->f->iformat->name, (long long) video_ends(m, k));
    put(o, b, (size_t) (n < (int) sizeof b ? n : (int) sizeof b - 1));
}
