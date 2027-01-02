package com.abdulrahman.hardsubocr.core

import java.io.ByteArrayOutputStream

/**
 * 3.0.52: a saved picture of a line, read later from its folder as well as from its video.
 *
 * The picture a folder gets is the line's clearest frame, whole. The job that found it knows more: what it is best read from
 * (its frames laid over one another, and the colours its letters are drawn in: [Reading]), and what its video says of it
 * (its region, the pictures before it that show the same line: [Origin]). All of it goes into the picture's file, in
 * application segments (APP11) that everything else that opens a JPEG passes over. A folder of another program, or of an
 * older version, has none, and its pictures are read as they are.
 */
object SavedPicture {
    /** What a line is read from: a JPEG, and the colours of its letters in it ([LetterTrack.Line.inks]). */
    class Reading(val jpeg: ByteArray, val inks: List<IntArray>)

    /** An earlier picture whose letters stayed on the screen into this one; [twin]: both show the same letters and nothing beside them. */
    data class Link(val startUs: Long, val twin: Boolean)

    /** What the video says of the picture's line. */
    data class Origin(
        /** The letters engine found it: a line whose reading has no word of Arabic is a shape of the scene. */
        val byLetters: Boolean,
        /** Its region, and all the regions its video was read by, in their order (none: not known). */
        val region: Int, val regions: List<Regions.Span>,
        val startUs: Long, val endUs: Long,
        val links: List<Link> = emptyList(),
        /** The columns that are the line's, where logos may stand at the picture's sides ([Regions.span]); null: all of them. */
        val keep: IntRange? = null,
        /** 3.0.60: the boxes a logo beside it stands in ([Regions.fills]), to be left out of what is read. */
        val fills: List<IntArray> = emptyList()
    ) {
        /** 3.0.60: it is a text of the picture itself ([ScreenTexts]), of no region. */
        val onScreen: Boolean get() = regions.getOrNull(region) == Regions.SCREEN
    }

    private val NAME = "HSOCR-LINE\u0000".toByteArray(Charsets.US_ASCII)
    private const val APP11 = 0xEB
    private const val MOST = 65_533 - 2       // a segment's length counts its own two bytes
    private const val VERSION = 1
    /** So much of a file holds its [Origin] ([origin]): the first segments' heads and it. */
    const val HEAD = 4096

    private class Out { val b = ByteArrayOutputStream(); fun u8(v: Int) = b.write(v); fun u16(v: Int) { u8((v shr 8) and 255); u8(v and 255) }; fun u64(v: Long) { for (k in 7 downTo 0) u8((v shr (8 * k)).toInt() and 255) } }
    private class In(val b: ByteArray, var at: Int, val end: Int = b.size) {
        fun u8(): Int { if (at >= end) throw IndexOutOfBoundsException(); return b[at++].toInt() and 255 }
        fun u16() = (u8() shl 8) or u8()
        fun s16() = u16().toShort().toInt()
        fun u64(): Long { var v = 0L; repeat(8) { v = (v shl 8) or u8().toLong() }; return v }
    }
    private fun share(v: Float) = Math.round(v.coerceIn(0f, 1f) * 65_535)

    private fun written(o: Origin?): ByteArray {
        val w = Out(); if (o == null) return ByteArray(0)
        w.u8(if (o.byLetters) 1 else 0); w.u8(o.region); w.u8(o.regions.size)
        for (r in o.regions) { w.u16(share(r.top)); w.u16(share(r.bottom)) }
        w.u64(o.startUs); w.u64(o.endUs)
        w.u16(o.keep?.first ?: 0xFFFF); w.u16(o.keep?.last ?: 0xFFFF)
        val links = o.links.take(200); w.u8(links.size)
        for (l in links) { w.u64(l.startUs); w.u8(if (l.twin) 1 else 0) }
        // (3.0.60: after all that a version before it reads)
        val fills = o.fills.take(20); w.u8(fills.size); for (q in fills) for (v in q) w.u16(v)
        return w.b.toByteArray()
    }

    private fun read(q: In): Origin {
        val letters = q.u8() and 1 == 1; val region = q.u8(); val regions = List(q.u8()) { Regions.Span(q.u16() / 65_535f, q.u16() / 65_535f) }
        val from = q.u64(); val to = q.u64(); val k0 = q.u16(); val k1 = q.u16()
        val links = List(q.u8()) { Link(q.u64(), q.u8() == 1) }
        val fills = if (q.at < q.end) List(q.u8()) { IntArray(4) { q.u16() } } else emptyList()
        return Origin(letters, region, regions, from, to, links, if (k0 == 0xFFFF) null else k0..k1, fills)
    }

    /** [picture] (a JPEG) with what is known of it in it; [picture] itself where it cannot be put in, or nothing is. */
    fun with(picture: ByteArray, reading: Reading?, origin: Origin? = null): ByteArray {
        if (reading == null && origin == null) return picture
        if (picture.size < 4 || picture[0] != 0xFF.toByte() || picture[1] != 0xD8.toByte()) return picture
        if (reading != null && (reading.inks.size > 255 || reading.inks.any { it.size != 8 })) return picture
        val head = Out(); val known = written(origin); val check = check(picture)
        head.u8(VERSION); head.u16((check shr 16).toInt() and 0xFFFF); head.u16(check.toInt() and 0xFFFF)
        head.u16(known.size); head.b.write(known)
        head.u8(reading?.inks?.size ?: 0)
        for (q in reading?.inks.orEmpty()) for (v in q) head.u16(v and 0xFFFF)
        val all = head.b.toByteArray() + (reading?.jpeg ?: ByteArray(0))
        val room = MOST - NAME.size - 4
        val parts = (all.size + room - 1) / room
        if (parts > 255) return picture
        // after the file's first segment (JFIF), where the readers of JPEGs expect it
        var at = 2
        if (picture.size > 6 && picture[2] == 0xFF.toByte() && picture[3] == 0xE0.toByte()) at = 4 + ((picture[4].toInt() and 255) shl 8 or (picture[5].toInt() and 255))
        if (at > picture.size) return picture
        val out = ByteArrayOutputStream(picture.size + all.size + parts * 32)
        out.write(picture, 0, at)
        for (k in 0 until parts) {
            val from = k * room; val n = minOf(room, all.size - from); val length = 2 + NAME.size + 4 + n
            out.write(0xFF); out.write(APP11); out.write(length shr 8); out.write(length and 255)
            out.write(NAME); out.write(k + 1); out.write(parts); out.write(n shr 8); out.write(n and 255)
            out.write(all, from, n)
        }
        out.write(picture, at, picture.size - at)
        return out.toByteArray()
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)

    /** The application segments at the head of a JPEG: where each begins and ends (past [picture]'s end when only its head is here), and whether it is one of [with]'s. */
    private fun segments(picture: ByteArray): List<Triple<Int, Int, Boolean>> {
        val out = ArrayList<Triple<Int, Int, Boolean>>()
        if (picture.size < 4 || u16(picture, 0) != 0xFFD8) return out
        var at = 2
        while (at + 4 <= picture.size && u16(picture, at) in 0xFFE0..0xFFEF) {
            val length = u16(picture, at + 2); val end = at + 2 + length
            if (length < 2) break
            val body = at + 4
            out.add(Triple(at, end, u16(picture, at) == 0xFF00 + APP11 && length >= 6 + NAME.size && body + NAME.size + 4 <= picture.size && NAME.indices.all { picture[body + it] == NAME[it] }))
            at = end
        }
        return out
    }

    /** [picture] without what it carries, for an engine that reads the picture as it is: nothing of it is sent. */
    fun bare(picture: ByteArray): ByteArray {
        val own = segments(picture).filter { it.third && it.second <= picture.size }
        if (own.isEmpty()) return picture
        val out = ByteArrayOutputStream(picture.size); var at = 0
        for ((from, end, _) in own) { out.write(picture, at, from - at); at = end }
        out.write(picture, at, picture.size - at)
        return out.toByteArray()
    }

    /**
     * What the line of [picture] is read from, or null when it carries nothing of it, or not all of it, or has been changed
     * since (its check, a CRC-32 of the file without it, no longer fits): then the picture is read as it is now.
     */
    fun of(picture: ByteArray): Reading? {
        val got = ByteArrayOutputStream(); var next = 1; var parts = 0
        for ((at, end, own) in segments(picture)) if (own) {
            val body = at + 4
            val k = picture[body + NAME.size].toInt() and 255; val of = picture[body + NAME.size + 1].toInt() and 255; val n = u16(picture, body + NAME.size + 2)
            if (end > picture.size || k != next || (parts != 0 && of != parts) || body + NAME.size + 4 + n > end) return null
            parts = of; next++; got.write(picture, body + NAME.size + 4, n)
        }
        if (parts == 0 || next != parts + 1) return null
        val b = got.toByteArray(); val q = In(b, 0)
        return runCatching {
            if (q.u8() != VERSION) return null
            if (((q.u16().toLong() shl 16) or q.u16().toLong()) != check(bare(picture))) return null
            val known = q.u16(); q.at += known
            val inks = List(q.u8()) { IntArray(8) { q.s16() } }
            if (q.at >= b.size) null else Reading(b.copyOfRange(q.at, b.size), inks)
        }.getOrNull()
    }

    /** What the video said of [picture]'s line, or null; its first [HEAD] bytes are enough. */
    fun origin(picture: ByteArray): Origin? {
        val at = (segments(picture).firstOrNull { it.third } ?: return null).first + 4 + NAME.size
        return runCatching {
            if (picture[at].toInt() != 1) return null
            val q = In(picture, at + 4)
            if (q.u8() != VERSION) return null
            q.at += 4
            val known = q.u16()
            if (known == 0) null else read(In(picture, q.at, minOf(picture.size, q.at + known)))
        }.getOrNull()
    }

    private fun check(b: ByteArray): Long = java.util.zip.CRC32().also { it.update(b) }.value
}
