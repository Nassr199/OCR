package com.abdulrahman.hardsubocr.core

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.Inflater
import kotlin.math.min
import kotlin.math.roundToLong

/** A file read from any place in it. */
interface Bytes {
    val size: Long
    /** What there is at [at], no more than [n], into [to] from [from] on: how many; 0 or less: nothing. */
    fun read(at: Long, to: ByteArray, from: Int, n: Int): Int
}

class ChannelBytes(private val c: FileChannel) : Bytes {
    override val size: Long = c.size()
    override fun read(at: Long, to: ByteArray, from: Int, n: Int): Int = c.read(ByteBuffer.wrap(to, from, n), at)
}

/**
 * 3.0.62: the subtitles inside a Matroska file (.mkv, .mks, .webm), and the fonts that came with them; by the format's own description
 * (RFC 8794, RFC 9559). Of the ways of Subtitle Edit (libse/ContainerFormats/Matroska) and Aegisub (src/mkv_wrap.cpp), two things are theirs:
 *
 * - the file's index says where each line lies, and a film of many gigabytes is read in a moment. An index need not have them all: it is
 *   trusted where the file's own count of the track's lines agrees with it, or where the program that wrote the file is one that puts
 *   every line in it ([indexed]); what lies at each place has to be what it was said to be. Else the film is gone through from end to end,
 *   its pictures and sounds passed over unread;
 * - an ASS track is its script again: its head as the track has it, its lines in the order they had in the script.
 */
class Matroska private constructor(private val src: Bytes, private val e: Ebml) {
    /** How the bytes of a track are packed: 0 zlib, 3 the same first bytes of every one left out. */
    internal class Packing(val algorithm: Int, val scope: Int, val settings: ByteArray)

    class Track internal constructor(
        val number: Int, val codec: String,
        /** «ara», «eng», «pt-BR»…, as the file has it; empty: not said. */
        val language: String, val title: String, val default: Boolean, val forced: Boolean, val hearing: Boolean, val comment: Boolean,
        /** What stands before a script's lines (ASS), or a WebVTT file's cues. */
        val head: String,
        internal val usual: Long, private val packings: List<Packing>, internal val readable: Boolean
    ) {
        /** How many lines it has, where the file says. */
        var count: Int? = null; internal set
        /** What it is written in; null: pictures, or what this app does not read. */
        val format: SubFormat? = if (!readable) null else when (codec.uppercase()) {
            "S_TEXT/UTF8", "S_TEXT/ASCII" -> SubFormat.SUBRIP
            "S_TEXT/ASS", "S_ASS", "S_TEXT/SSA", "S_SSA" -> SubFormat.ASSA
            "S_TEXT/WEBVTT" -> SubFormat.WEBVTT
            else -> if (codec.startsWith("D_WEBVTT", true)) SubFormat.WEBVTT else null
        }
        val pictures: Boolean = codec.uppercase().let { it == "S_HDMV/PGS" || it == "S_VOBSUB" || it == "S_DVBSUB" || it.startsWith("S_IMAGE") }
        internal fun open(b: ByteArray, scope: Int = 1): ByteArray? {
            var x = b
            for (p in packings.asReversed()) if (p.scope and scope != 0) x = (if (p.algorithm == 3) p.settings + x else inflated(x)) ?: return null
            return x
        }
    }

    /** A file that came with the film. */
    class Attached(val name: String, val kind: String, internal val at: Long, val size: Long) {
        val isFont: Boolean get() = name.substringAfterLast('.').lowercase() in FONTS || kind.contains("font", true) || kind.contains("opentype", true) || kind.contains("truetype", true)
    }

    /** A line as the film has it, in ms of the film; [end] is null where it does not say; [aside]: a WebVTT cue's settings and its name. */
    class Line(val start: Long, val end: Long?, val data: ByteArray, val aside: String?)

    /** Its subtitles, of whatever kind. */
    var tracks: List<Track> = emptyList(); private set
    var attached: List<Attached> = emptyList(); private set
    /** There is a film in it, not subtitles alone (.mks). */
    var hasPicture = false; private set

    private var begin = 0L
    private var end = 0L
    private var scale = 1_000_000L
    private var muxer = ""
    private var writer = ""
    private var cues = -1L
    private var tags = -1L
    private var files = -1L
    private var first = -1L
    /** When the film begins, ms: what players count from ([Film]). */
    private var zero = 0L
    private val uids = HashMap<Long, Int>()
    private val counts = HashMap<Int, Long>()
    /** The places of the subtitles' lines by the file's index: cluster, place in it, time. */
    private var places: Map<Int, List<LongArray>>? = null
    private val read = HashMap<Int, List<Line>>()

    // ---------------------------------------------------------------------------------------------- the head of the file

    private fun ms(t: Long): Long = (t.toDouble() * scale / 1e6).roundToLong()

    private fun head(): Boolean {
        if (e.id() != EBML) return false
        val size = e.size(); val to = e.at + size
        if (size < 0) return false
        var type = "matroska"
        e.each(to) { id, n, _ -> if (id == DOC_TYPE) type = e.text(n) }
        if (!type.startsWith("matroska") && !type.startsWith("webm")) return false
        e.at = to
        var id = e.id()
        while (id == VOID || id == CRC) { val n = e.size(); if (n < 0) return false; e.at += n; id = e.id() }
        if (id != SEGMENT) return false
        val long = e.size()
        begin = e.at
        end = if (long < 0) src.size else min(begin + long, src.size)
        var info = -1L; var list = -1L; var more = -1L
        var known = false; var listed = false
        fun seeks(to: Long) = e.each(to) { k, _, o -> if (k == SEEK) {
            var what = 0L; var where = -1L
            e.each(o) { x, n, _ -> if (x == SEEK_ID) what = e.num(n) else if (x == SEEK_POSITION) where = e.num(n) }
            if (where in 0 until end - begin) when (what.toInt()) {
                INFO -> info = begin + where; TRACKS -> list = begin + where; CUES -> cues = begin + where; TAGS -> tags = begin + where
                ATTACHMENTS -> files = begin + where; SEEK_HEAD -> if (more < 0) more = begin + where
            }
        } }
        // what is before the film itself; the rest is where the seek head says
        while (e.at < end) {
            val here = e.at
            val k = e.id(); val n = e.size()
            val o = if (n < 0) end else min(e.at + n, end)
            if (k == CLUSTER) { first = here; break }
            when (k) {
                0 -> break
                SEEK_HEAD -> seeks(o)
                INFO -> { info(o); known = true }
                TRACKS -> { list(o); listed = true }
                CUES -> cues = here
                TAGS -> tags = here
                ATTACHMENTS -> files = here
            }
            e.at = o
        }
        fun there(at: Long, id: Int, what: (Long) -> Unit): Boolean {
            if (at < 0) return false
            e.at = at
            if (e.id() != id) return false
            val n = e.size()
            what(if (n < 0) end else min(e.at + n, end))
            return true
        }
        if (more >= 0) there(more, SEEK_HEAD, ::seeks)
        if (!known) there(info, INFO, ::info)
        if (!listed) listed = there(list, TRACKS, ::list)
        if (!listed) return false
        if (files >= 0) there(files, ATTACHMENTS, ::files)
        if (tags >= 0) runCatching { there(tags, TAGS, ::tags) }.onFailure { counts.clear() }
        for (t in tracks) t.count = counts[t.number]?.takeIf { it in 0..10_000_000 }?.toInt()
        // (a file of subtitles alone begins with the first of them, and its times are the film's all the same)
        if (first >= 0 && hasPicture) { e.at = first; e.id(); val n = e.size(); time(if (n < 0) end else min(e.at + n, end))?.let { zero = ms(it).coerceAtLeast(0) } }
        return true
    }

    private fun info(to: Long) = e.each(to) { id, n, _ ->
        when (id) { TIMESTAMP_SCALE -> e.num(n).takeIf { it > 0 }?.let { scale = it }; MUXING_APP -> muxer = e.text(n); WRITING_APP -> writer = e.text(n) }
    }

    private fun list(to: Long) {
        val out = ArrayList<Track>()
        e.each(to) { id, _, o -> if (id == TRACK_ENTRY) {
            var number = 0; var uid = 0L; var type = 0; var codec = ""; var head: ByteArray? = null; var usual = 0L
            var old = "eng"; var tag = ""; var title = ""
            var default = true; var forced = false; var hearing = false; var comment = false
            val packings = ArrayList<Pair<Long, Packing>>(); var can = true
            e.each(o) { k, n, p ->
                when (k) {
                    TRACK_NUMBER -> number = e.num(n).toInt(); TRACK_UID -> uid = e.num(n); TRACK_TYPE -> type = e.num(n).toInt()
                    CODEC_ID -> codec = e.text(n).trim(); CODEC_PRIVATE -> if (type != 1 && n <= MOST) head = e.bytes(n.toInt())
                    LANGUAGE -> old = e.text(n); LANGUAGE_TAG -> tag = e.text(n); NAME -> title = e.text(n).trim()
                    FLAG_DEFAULT -> default = e.num(n) != 0L; FLAG_FORCED -> forced = e.num(n) != 0L; FLAG_HEARING -> hearing = e.num(n) != 0L; FLAG_COMMENT -> comment = e.num(n) != 0L
                    DEFAULT_DURATION -> usual = e.num(n)
                    ENCODINGS -> e.each(p) { x, _, q -> if (x == ENCODING) {
                        var order = 0L; var scope = 1; var algorithm = 0; var settings = ByteArray(0); var kind = 0
                        e.each(q) { y, m, s -> when (y) {
                            ENCODING_ORDER -> order = e.num(m); ENCODING_SCOPE -> scope = e.num(m).toInt(); ENCODING_TYPE -> kind = e.num(m).toInt()
                            COMPRESSION -> e.each(s) { z, l, _ -> if (z == ALGORITHM) algorithm = e.num(l).toInt() else if (z == SETTINGS && l <= 4096) settings = e.bytes(l.toInt()) }
                        } }
                        // (kept from others by a key, or packed in a way hardly any file is)
                        if (kind != 0 || algorithm != 0 && algorithm != 3) can = false
                        packings.add(order to Packing(algorithm, scope, settings))
                    } }
                }
            }
            if (type == 1) hasPicture = true
            if (type == 17 && number > 0) {
                val packs = packings.sortedBy { it.first }.map { it.second }
                val bare = Track(number, codec, "", "", default, forced, hearing, comment, "", usual, packs, can)
                val text = head?.let { bare.open(it, 2) }?.let { String(it, Charsets.UTF_8).trimEnd('\u0000') } ?: ""
                val language = tag.ifEmpty { old }.takeIf { it != "und" } ?: ""
                out.add(Track(number, codec, language, title, default, forced, hearing, comment, text, usual, packs, can))
                if (uid != 0L) uids[uid] = number
            }
        } }
        tracks = out
    }

    private fun files(to: Long) {
        val out = ArrayList<Attached>()
        e.each(to) { id, _, o -> if (id == ATTACHED_FILE) {
            var name = ""; var kind = ""; var at = -1L; var size = 0L
            e.each(o) { k, n, _ -> when (k) { FILE_NAME -> name = e.text(n); FILE_KIND -> kind = e.text(n); FILE_DATA -> { at = e.at; size = n } } }
            if (at >= 0 && size > 0 && at + size <= src.size) out.add(Attached(name, kind, at, size))
        } }
        attached = out
    }

    /** The count of each track's lines, where the program that wrote the film has told it (mkvmerge does), and none has changed it since. */
    private fun tags(to: Long) = e.each(to) { id, _, o -> if (id == TAG) {
        val of = ArrayList<Long>(); var frames = -1L; var by: String? = null
        e.each(o) { k, _, p ->
            if (k == TARGETS) e.each(p) { x, n, _ -> if (x == TAG_TRACK) of.add(e.num(n)) }
            else if (k == SIMPLE_TAG) {
                var name = ""; var value = ""
                e.each(p) { x, n, _ -> if (x == TAG_NAME) name = e.text(n) else if (x == TAG_STRING && n <= 512) value = e.text(n) }
                if (name == "NUMBER_OF_FRAMES") frames = value.trim().toLongOrNull() ?: -1 else if (name == "_STATISTICS_WRITING_APP") by = value
            }
        }
        if (of.size == 1 && frames >= 0 && (by == null || by == writer)) uids[of[0]]?.let { counts[it] = frames }
    } }

    /** The time of the cluster [e] is in: said first in it, but for what guards it. */
    private fun time(to: Long): Long? {
        while (e.at < to) {
            val id = e.id(); val n = e.size()
            if (id == TIMESTAMP) return e.num(n)
            if (n < 0 || id != CRC && id != VOID && id != 0xA7 && id != 0xAB) return null
            e.at += n
        }
        return null
    }

    // ---------------------------------------------------------------------------------------------- the lines

    /**
     * The lines of the track are known by the file's index alone. Those most films are written with put them all in it (mkvmerge, FFmpeg),
     * others some or none: the file's own count of them has to agree; or, where it has none, the film as far as it is looked into.
     */
    fun indexed(track: Track): Boolean {
        val l = (places ?: runCatching { index() }.getOrDefault(emptyMap()).also { places = it })[track.number] ?: return false
        val count = counts[track.number]
        return if (count != null) l.size.toLong() == count else (muxer.startsWith("Lavf") || writer.startsWith("mkvmerge")) && track.number in (sure ?: runCatching { agreed() }.getOrDefault(emptySet()).also { sure = it })
    }
    private var sure: Set<Int>? = null

    /** The clusters the index knows of. */
    private var clusters: Set<Long> = emptySet()

    /**
     * Of the tracks the file has no count of, those that have in some clusters of the film, from its beginning to its end, as many lines as
     * the index says of each. One look for all of them, however many languages there are.
     */
    private fun agreed(): Set<Int> {
        val by = places!!.filterKeys { it !in counts }.mapValues { (_, l) -> l.groupingBy { it[0] }.eachCount() }
        fun some(all: List<Long>, n: Int): List<Long> = if (all.size <= n) all else (0 until n).map { all[it * (all.size - 1) / (n - 1)] }
        val looked = some(clusters.sorted(), 10).toHashSet()
        for (b in by.values) if (looked.count { it in b } < 3) looked += some(b.keys.sorted(), 3)
        val out = by.keys.toHashSet()
        e.stretch(32_768)
        for (at in looked.sorted()) {
            val had = HashMap<Int, Int>()
            through({ true }, by.keys, begin + at, begin + at + 1) { n, _ -> had.merge(n, 1, Int::plus) }
            out.removeAll { (had[it] ?: 0) != (by.getValue(it)[at] ?: 0) }
        }
        return out
    }

    private fun index(): Map<Int, List<LongArray>> {
        if (cues < 0) return emptyMap()
        e.at = cues
        if (e.id() != CUES) return emptyMap()
        val n = e.size()
        if (n < 0 || n > MOST) return emptyMap()
        val mine = tracks.mapTo(HashSet()) { it.number }
        val known = HashSet<Long>()
        val out = HashMap<Int, ArrayList<LongArray>>()
        e.each(min(e.at + n, end)) { id, _, o -> if (id == CUE_POINT) {
            var at = -1L
            e.each(o) { k, m, p ->
                if (k == CUE_TIME) at = e.num(m)
                else if (k == CUE_PLACES) {
                    var track = 0; var cluster = -1L; var inside = -1L
                    e.each(p) { x, l, _ -> when (x) { CUE_TRACK -> track = e.num(l).toInt(); CUE_CLUSTER -> cluster = e.num(l); CUE_RELATIVE -> inside = e.num(l) } }
                    if (cluster in 0 until end - begin) known.add(cluster)
                    if (track in mine) out.getOrPut(track) { ArrayList() }.add(longArrayOf(cluster, inside, at))
                }
            }
        } }
        clusters = known
        // (one that does not say where in its cluster a line is, is no help)
        return out.filterValues { l -> l.all { it[0] >= 0 && it[1] >= 0 && it[2] >= 0 && begin + it[0] < end } }.mapValues { (_, l) -> l.sortedWith(compareBy({ it[0] }, { it[1] })) }
    }

    /** The lines at these places of the index; null: something else lies there. */
    private fun at(track: Track, l: List<LongArray>, told: ((Float) -> Boolean)?): List<Line>? {
        val out = ArrayList<Line>(l.size)
        var cluster = -1L; var data = 0L; var stamp = 0L; var stop = 0L
        for ((k, c) in l.withIndex()) {
            if (told != null && k and 31 == 0 && !told(k.toFloat() / l.size)) return emptyList()
            if (c[0] != cluster) {
                e.at = begin + c[0]
                if (e.id() != CLUSTER) return null
                val n = e.size()
                data = e.at; stop = if (n < 0) end else min(data + n, end)
                stamp = time(stop) ?: return null
                cluster = c[0]
            }
            e.at = data + c[1]
            if (e.at >= stop) return null
            val id = e.id(); val n = e.size()
            if (id != SIMPLE_BLOCK && id != BLOCK_GROUP || n < 0 || n > MOST || e.at + n > stop) return null
            val line = block(id, e.at + n, stamp) { it == track.number }?.second ?: return null
            if (line.start != ms(c[2]) - zero) return null
            out.add(line)
        }
        return out
    }

    /** A block, or a group of one and what is said of it: its track and its line, if the track is [wanted]. */
    private fun block(id: Int, to: Long, stamp: Long, wanted: (Int) -> Boolean): Pair<Int, Line>? {
        var track = 0; var start = 0L; var data: ByteArray? = null; var long = -1L; var aside: String? = null
        fun one(end: Long): Boolean {
            track = e.size().toInt()
            if (!wanted(track)) return false
            start = stamp + e.num(2).toShort()
            // (several in one block: never lines of a subtitle)
            if (e.num(1).toInt() and 6 != 0 || end < e.at || end - e.at > MOST) return false
            data = e.bytes((end - e.at).toInt())
            return true
        }
        if (id == SIMPLE_BLOCK) { if (!one(to)) return null }
        else e.each(to) { k, n, o -> when (k) {
            BLOCK -> if (!one(o)) return null
            BLOCK_DURATION -> long = e.num(n)
            ADDITIONS -> e.each(o) { x, _, p -> if (x == ADDITION) { var which = 1L; var text: String? = null; e.each(p) { y, m, _ -> if (y == ADDITION_ID) which = e.num(m) else if (y == ADDITION_DATA && m <= 65_536) text = e.text(m) }; if (which == 1L) aside = text } }
        } }
        val d = data ?: return null
        // (one without a length may say so with all its bits)
        return track to Line(ms(start) - zero, if (long > 0 && long < 1L shl 40) ms(start + long) - zero else null, d, aside)
    }

    /**
     * The lines of [track]. Not by the index, all the written subtitles are read on the one way through the film, and are there for the next
     * one that is asked for. [told]: how far it is, 0 to 1; false from it gives it up. Null: it was given up.
     */
    fun lines(track: Track, told: ((Float) -> Boolean)? = null): List<Line>? {
        read[track.number]?.let { return it }
        var on = true
        val tell: (Float) -> Boolean = { on = on && told?.invoke(it) != false; on }
        if (indexed(track)) {
            e.stretch(4096)
            val got = runCatching { at(track, places!![track.number]!!, tell) }.getOrNull()
            if (!on) return null
            if (got != null) { read[track.number] = got; return got }
        }
        val all = tracks.filter { it.format != null || it === track }.associate { it.number to ArrayList<Line>() }
        e.stretch(32_768)
        through(tell, all.keys) { n, l -> all[n]?.add(l) }
        if (!on) return null
        read.putAll(all)
        return read[track.number]
    }

    /** The lines of the [wanted] tracks from one cluster on, the film's first, and of those that begin before [until]. */
    private fun through(told: (Float) -> Boolean, wanted: Set<Int>, since: Long = if (first >= 0) first else begin, until: Long = end, give: (Int, Line) -> Unit) {
        e.at = since
        while (e.at < until) {
            val here = e.at
            if (!told(((here - begin).toDouble() / (end - begin).coerceAtLeast(1)).toFloat())) return
            val id = e.id(); val n = e.size()
            if (id == CLUSTER) {
                val to = if (n < 0) end else min(e.at + n, end)
                var stamp = 0L
                while (e.at < to) {
                    val was = e.at
                    val k = e.id(); val m = e.size()
                    // (a cluster that does not say how long it is ends where the next part of the film begins)
                    if (n < 0 && k in PARTS) { e.at = was; break }
                    if (k == 0 || m < 0) { e.at = if (n >= 0) to else was + 1; break }
                    val o = min(e.at + m, to)
                    when (k) {
                        TIMESTAMP -> stamp = e.num(m)
                        SIMPLE_BLOCK, BLOCK_GROUP -> runCatching { block(k, o, stamp) { it in wanted } }.getOrNull()?.let { (t, l) -> give(t, l) }
                    }
                    e.at = o
                }
            } else if (id in PARTS && n >= 0 || (id == VOID || id == CRC) && n >= 0) e.at = min(e.at + n, end)
            // a broken stretch: on to the next cluster
            else { e.at = here + 1; if (!e.find(CLUSTER, 8L shl 20)) return }
        }
    }

    /** The words of some line near the film's beginning, for each written track that has one there: what tells one subtitle from another at a glance. */
    fun samples(): Map<Int, String> {
        val out = HashMap<Int, String>()
        val left = ArrayList<Track>()
        fun best(t: Track, l: List<Line>): String? = l.asSequence().mapNotNull { words(t, it) }.filter { it.isNotBlank() }.toList().let { w -> w.firstOrNull { x -> x.count(Char::isLetter) in 9..60 } ?: w.maxByOrNull { x -> x.count(Char::isLetter).coerceAtMost(60) } }
        for (t in tracks) {
            if (t.format == null) continue
            val had = read[t.number]
            if (had != null) { best(t, had.take(40))?.let { out[t.number] = it }; continue }
            if (!indexed(t)) { left.add(t); continue }
            e.stretch(4096)
            // (past the names of those who made it, that many begin with)
            val l = places!![t.number]!!
            runCatching { at(t, l.drop(min(4, l.size / 3)).take(10), null) }.getOrNull()?.let { best(t, it) }?.let { out[t.number] = it }
        }
        if (left.isNotEmpty() && first >= 0) {
            val found = left.associate { it.number to ArrayList<Line>() }
            e.stretch(32_768)
            runCatching { through({ true }, found.keys, until = min(end, first + (24L shl 20))) { n, l -> found[n]!!.add(l) } }
            for (t in left) best(t, found[t.number]!!)?.let { out[t.number] = it }
        }
        return out
    }

    /** What a line says, without its fields and its tags. */
    private fun words(t: Track, l: Line): String? {
        var s = String(t.open(l.data) ?: return null, Charsets.UTF_8).trimEnd('\u0000')
        if (t.format == SubFormat.ASSA) { s = s.split(',', limit = 9).getOrNull(8) ?: return null; if (s.contains("\\p1")) return null; s = s.replace(Regex("\\{[^}]*\\}"), "").replace("\\N", " ").replace("\\n", " ").replace("\\h", " ") }
        else s = s.replace(Regex("<[^>]*>|\\{\\\\[^}]*\\}"), "")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    fun bytes(a: Attached): ByteArray? {
        if (a.size > Int.MAX_VALUE / 2) return null
        val b = ByteArray(a.size.toInt()); var n = 0
        while (n < b.size) { val k = src.read(a.at + n, b, n, b.size - n); if (k <= 0) return null; n += k }
        return b
    }

    // ---------------------------------------------------------------------------------------------- the subtitle they make

    /** The track as a subtitle file would have it, of these [lines]; null: it is not one that is written. */
    fun subtitle(track: Track, lines: List<Line>): SubDoc? {
        val whole = lines.mapNotNull { l ->
            val b = track.open(l.data) ?: return@mapNotNull null
            SubEntry(l.start, l.end ?: if (track.usual > 0) l.start + track.usual / 1_000_000 else -1, String(b, Charsets.UTF_8).trimEnd('\u0000').replace("\r\n", "\n").replace('\r', '\n')) to l.aside
        }
        return when (track.format) {
            null -> null
            SubFormat.SUBRIP -> SubDoc(SubFormat.SUBRIP, null, null, ended(whole.map { (x, _) -> x.copy(text = x.text.replace("\\N", "\n").trim('\n').trimEnd()) }.filter { it.text.isNotBlank() }.sortedBy { it.startMs }))
            SubFormat.WEBVTT -> vtt(track, whole)
            SubFormat.ASSA -> Script(track.head).of(ended(whole.map { it.first }))
        }
    }

    /** Lines that do not say when they end: at the next one's beginning, and no later than they take to be read (Subtitle Edit's FixShortDisplayTime). */
    private fun ended(l: List<SubEntry>): List<SubEntry> {
        if (l.none { it.endMs < 0 }) return l
        val starts = l.map { it.startMs }.sorted()
        return l.map { x ->
            if (x.endMs >= 0) return@map x
            val next = starts.binarySearch(x.startMs + 1).let { k -> starts.getOrNull(if (k < 0) -k - 1 else k) } ?: Long.MAX_VALUE
            x.copy(endMs = min(x.startMs + (x.text.count { !it.isWhitespace() } * 1000L / 15).coerceIn(1_000, 8_000), next))
        }
    }

    private fun vtt(track: Track, lines: List<Pair<SubEntry, String?>>): SubDoc {
        val sb = StringBuilder(track.head.trim().let { if (it.startsWith("WEBVTT")) it else "WEBVTT\n\n$it" }.trim()).append("\n\n")
        val apart = track.codec.startsWith("D_WEBVTT", true)
        val rows = lines.map { (x, aside) ->
            // WebM's own has a cue's name and its settings on two lines before its words; the usual one beside them
            val cut = if (apart) x.text.split('\n', limit = 3) else null
            x.copy(text = (if (cut == null) x.text else cut.getOrElse(2) { "" }).trim('\n')) to (if (cut == null) aside?.substringBefore('\n') ?: "" else cut.getOrElse(1) { "" }).trim()
        }.filter { it.first.text.isNotBlank() }.sortedBy { it.first.startMs }
        val times = ended(rows.map { it.first })
        for ((k, r) in rows.withIndex()) {
            sb.append(clock(times[k].startMs)).append(" --> ").append(clock(times[k].endMs))
            if (r.second.isNotEmpty()) sb.append(' ').append(r.second)
            sb.append('\n').append(r.first.text.replace(Regex("\n{2,}"), "\n")).append("\n\n")
        }
        val d = runCatching { SubFormats.load(sb.toString(), "x.vtt") }.getOrNull()
        return if (d != null && d.format == SubFormat.WEBVTT) d else SubDoc(SubFormat.WEBVTT, null, null, times)
    }
    private fun clock(ms: Long): String = Timestamps.srt(ms).replace(',', '.')

    /** The script an ASS track was made of. */
    private class Script(head: String) {
        private val before = ArrayList<String>()
        private val notes = ArrayList<String>()
        private val after = ArrayList<String>()

        init {
            // what is before its lines; notes among them, that players do not see and that were left with the head; and what was after them
            var part = 0
            for (l in ascii(head).removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
                val t = l.trim()
                if (t.startsWith('[') && t.endsWith(']')) part = if (t.equals("[Events]", true)) 1 else if (part == 0) 0 else 2
                when {
                    part == 0 -> before.add(l)
                    part == 2 -> after.add(l)
                    t.startsWith("Comment:", true) || t.startsWith("Dialogue:", true) -> notes.add(t)
                }
            }
        }
        /** (some programs leave zeros in it) */
        private fun ascii(s: String) = if ('\u0000' in s) s.replace("\u0000", "") else s

        fun of(rows: List<SubEntry>): SubDoc {
            var head = before.joinToString("\n").trimEnd()
            if (head.contains("[V4 Styles]", true) && !head.contains("[V4+ Styles]", true)) head = newer(head)
            // number in the script, layer, style, name, margins, effect, words
            class Row(val order: Long, val at: SubEntry, val text: String)
            val l = rows.mapNotNull { r ->
                val a = r.text.indexOf(','); val b = r.text.indexOf(',', a + 1)
                if (a < 0 || b < 0) null
                else Row(r.text.substring(0, a).trim().toLongOrNull() ?: 0, r, "Dialogue: ${r.text.substring(a + 1, b).trim().toIntOrNull() ?: 0},${AssTime.text(r.startMs)},${AssTime.text(r.endMs)},${r.text.substring(b + 1).replace("\n", "\\N")}")
            }.sortedBy { it.order }
            val out = StringBuilder(head).append("\n\n[Events]\n").append(Assa.EVENTS_FORMAT).append('\n')
            val exact = ArrayList<SubEntry?>()
            // each note before the first line that begins after it (Subtitle Edit)
            val held = notes.mapNotNull { n -> n.split(',', limit = 3).getOrNull(1)?.let { SyncTools.parseTimecode(it) }?.let { it to n } }.toMutableList()
            for (r in l) {
                val now = held.filter { it.first <= r.at.startMs }
                for (n in now) { out.append(n.second).append('\n'); exact.add(null) }
                held.removeAll(now)
                out.append(r.text).append('\n'); exact.add(r.at)
            }
            for (n in held) { out.append(n.second).append('\n'); exact.add(null) }
            if (after.isNotEmpty()) out.append('\n').append(after.joinToString("\n")).append('\n')
            val d = SubFormats.load(out.toString(), "x.ass")
            // the thousandths a script's own times do not have are kept with them
            if (d.entries.size != exact.size) return d
            return SubDoc(d.format, d.header, d.footer, d.entries.mapIndexed { k, x -> exact[k]?.let { x.copy(startMs = it.startMs, endMs = it.endMs) } ?: x })
        }

        /** The head of the older format (SSA) as this one has it. */
        private fun newer(head: String): String {
            val old = AssStylesFile.parse(head).styles
            val out = ArrayList<String>(); var inside = false
            for (l in head.split('\n')) {
                val t = l.trim()
                val begins = t.startsWith('[')
                if (begins) inside = t.equals("[V4 Styles]", true)
                if (inside) { if (begins) { out.add("[V4+ Styles]"); out.add(AssStyle.FORMAT); old.forEach { out.add(it.toString()) }; out.add("") } }
                else out.add(if (t.startsWith("ScriptType:", true)) "ScriptType: v4.00+" else l)
            }
            return out.joinToString("\n").trimEnd()
        }
    }

    companion object {
        /** The film in [src]; null: it is none of these, or its head cannot be read. */
        fun open(src: Bytes): Matroska? = runCatching { Matroska(src, Ebml(src, 65_536)).takeIf { it.head() } }.getOrNull()
        /** A file that begins with these bytes is one. */
        fun isOne(b: ByteArray): Boolean = b.size >= 4 && b[0] == 0x1A.toByte() && b[1] == 0x45.toByte() && b[2] == 0xDF.toByte() && b[3] == 0xA3.toByte()

        private val FONTS = setOf("ttf", "otf", "ttc", "otc")
        /** The most that is taken for one line, one track's head, the index. */
        private const val MOST = 32L shl 20

        private fun inflated(b: ByteArray): ByteArray? {
            val z = Inflater()
            return try {
                z.setInput(b)
                val out = java.io.ByteArrayOutputStream(b.size * 3); val c = ByteArray(8192)
                while (!z.finished()) { val n = z.inflate(c); if (n == 0) { if (z.finished()) break; return null }; out.write(c, 0, n); if (out.size() > MOST) return null }
                out.toByteArray()
            } catch (_: java.util.zip.DataFormatException) { null } finally { z.end() }
        }

        private const val EBML = 0x1A45DFA3; private const val DOC_TYPE = 0x4282; private const val VOID = 0xEC; private const val CRC = 0xBF
        private const val SEGMENT = 0x18538067; private const val SEEK_HEAD = 0x114D9B74; private const val SEEK = 0x4DBB; private const val SEEK_ID = 0x53AB; private const val SEEK_POSITION = 0x53AC
        private const val INFO = 0x1549A966; private const val TIMESTAMP_SCALE = 0x2AD7B1; private const val MUXING_APP = 0x4D80; private const val WRITING_APP = 0x5741
        private const val TRACKS = 0x1654AE6B; private const val TRACK_ENTRY = 0xAE; private const val TRACK_NUMBER = 0xD7; private const val TRACK_UID = 0x73C5; private const val TRACK_TYPE = 0x83
        private const val CODEC_ID = 0x86; private const val CODEC_PRIVATE = 0x63A2; private const val LANGUAGE = 0x22B59C; private const val LANGUAGE_TAG = 0x22B59D; private const val NAME = 0x536E
        private const val FLAG_DEFAULT = 0x88; private const val FLAG_FORCED = 0x55AA; private const val FLAG_HEARING = 0x55AB; private const val FLAG_COMMENT = 0x55AF; private const val DEFAULT_DURATION = 0x23E383
        private const val ENCODINGS = 0x6D80; private const val ENCODING = 0x6240; private const val ENCODING_ORDER = 0x5031; private const val ENCODING_SCOPE = 0x5032; private const val ENCODING_TYPE = 0x5033
        private const val COMPRESSION = 0x5034; private const val ALGORITHM = 0x4254; private const val SETTINGS = 0x4255
        private const val CLUSTER = 0x1F43B675; private const val TIMESTAMP = 0xE7; private const val SIMPLE_BLOCK = 0xA3; private const val BLOCK_GROUP = 0xA0; private const val BLOCK = 0xA1; private const val BLOCK_DURATION = 0x9B
        private const val ADDITIONS = 0x75A1; private const val ADDITION = 0xA6; private const val ADDITION_ID = 0xEE; private const val ADDITION_DATA = 0xA5
        private const val CUES = 0x1C53BB6B; private const val CUE_POINT = 0xBB; private const val CUE_TIME = 0xB3; private const val CUE_PLACES = 0xB7; private const val CUE_TRACK = 0xF7; private const val CUE_CLUSTER = 0xF1; private const val CUE_RELATIVE = 0xF0
        private const val TAGS = 0x1254C367; private const val TAG = 0x7373; private const val TARGETS = 0x63C0; private const val TAG_TRACK = 0x63C5; private const val SIMPLE_TAG = 0x67C8; private const val TAG_NAME = 0x45A3; private const val TAG_STRING = 0x4487
        private const val ATTACHMENTS = 0x1941A469; private const val ATTACHED_FILE = 0x61A7; private const val FILE_NAME = 0x466E; private const val FILE_KIND = 0x4660; private const val FILE_DATA = 0x465C
        private const val CHAPTERS = 0x1043A770
        private val PARTS = setOf(CLUSTER, SEEK_HEAD, INFO, TRACKS, CUES, TAGS, ATTACHMENTS, CHAPTERS)
    }
}

/** The parts such a file is made of: a name, a length, and what is in it. What is broken ends in an error. */
internal class Ebml(private val src: Bytes, stretch: Int) {
    private var b = ByteArray(stretch); private var from = 0L; private var n = 0
    /** The place of the next byte. */
    var at = 0L

    /** So many bytes are read at once: much where all is wanted, little where it is a line here and one there. */
    fun stretch(size: Int) { if (b.size != size) { b = ByteArray(size); n = 0 } }

    /** The next [k] bytes are in hand; false: the file ends before them. */
    private fun has(k: Int): Boolean {
        if (at >= from && at + k <= from + n) return true
        val keep = if (at >= from && at < from + n) (from + n - at).toInt() else 0
        if (keep > 0) System.arraycopy(b, (at - from).toInt(), b, 0, keep)
        from = at; n = keep
        while (n < k) { val r = src.read(from + n, b, n, b.size - n); if (r <= 0) return false; n += r }
        return true
    }
    private fun next(): Int { if (!has(1)) throw End(); return b[(at++ - from).toInt()].toInt() and 0xFF }

    class End : Exception("the file ends inside it")

    /** A name, its mark in it; 0: that is none. */
    fun id(): Int {
        if (!has(1)) return 0
        val f = next()
        val k = Integer.numberOfLeadingZeros(f) - 24
        if (k > 3) return 0
        var v = f
        repeat(k) { if (!has(1)) return 0; v = v shl 8 or next() }
        return v
    }

    /** A length (or a track's number); -1: it is not said. */
    fun size(): Long {
        if (!has(1)) return -1
        val f = next()
        val k = Integer.numberOfLeadingZeros(f) - 24
        if (k > 7) return -1
        var v = (f and (0x7F shr k)).toLong()
        repeat(k) { v = v shl 8 or next().toLong() }
        return if (v == (1L shl 7 * (k + 1)) - 1) -1 else v
    }

    fun num(k: Long): Long = num(k.toInt().also { if (k !in 0..8) throw End() })
    fun num(k: Int): Long { var v = 0L; repeat(k) { v = v shl 8 or next().toLong() }; return v }
    fun bytes(k: Int): ByteArray {
        val out = ByteArray(k)
        val had = if (at >= from && at < from + n) min(k.toLong(), from + n - at).toInt() else 0
        if (had > 0) System.arraycopy(b, (at - from).toInt(), out, 0, had)
        var m = had
        if (k - m <= b.size) { if (m < k) { at += m; if (!has(k - m)) throw End(); System.arraycopy(b, 0, out, m, k - m); at += k - m } else at += k }
        else { while (m < k) { val r = src.read(at + m, out, m, k - m); if (r <= 0) throw End(); m += r }; at += k }
        return out
    }
    fun text(k: Long): String = if (k < 0 || k > 1 shl 20) throw End() else String(bytes(k.toInt()), Charsets.UTF_8).substringBefore('\u0000')

    /** Each part up to [to]: its name, its length, and where it ends; whatever of it was read, the next one begins there. */
    inline fun each(to: Long, what: (id: Int, size: Long, end: Long) -> Unit) {
        while (at < to) {
            val id = id(); val n = size()
            if (id == 0 || n < 0 || at + n > to) { at = to; return }
            val o = at + n
            what(id, n, o)
            at = o
        }
        at = to
    }

    /** To the next place [id] stands at, no further than [far]. */
    fun find(id: Int, far: Long): Boolean {
        val stop = at + far
        var w = 0; var had = 0
        while (at < stop) {
            if (!has(1)) return false
            w = w shl 8 or next()
            if (++had >= 4 && w == id) { at -= 4; return true }
        }
        return false
    }
}
