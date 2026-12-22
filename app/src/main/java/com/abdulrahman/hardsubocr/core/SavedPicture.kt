package com.abdulrahman.hardsubocr.core

import java.io.ByteArrayOutputStream

/**
 * 3.0.52: a saved picture of a line, read later from its folder as well as from its video.
 *
 * The picture a folder gets is the line's clearest frame, whole. What the engine reads from is better: the line's frames
 * laid over one another, with the colours its letters are drawn in. Both now go into the picture's file, in application
 * segments (APP11) that everything else that opens a JPEG passes over; [of] gives them back. A folder of another program,
 * or of an older version, has none, and its pictures are read as they are; so is a picture changed since (its check, a
 * CRC-32 of the file without them, no longer fits).
 */
object SavedPicture {
    /** What a line is read from: a JPEG, and the colours of its letters in it ([LetterTrack.Line.inks]). */
    class Reading(val jpeg: ByteArray, val inks: List<IntArray>)

    private val NAME = "HSOCR-LINE\u0000".toByteArray(Charsets.US_ASCII)
    private const val APP11 = 0xEB
    private const val MOST = 65_533 - 2       // a segment's length counts its own two bytes
    private const val VERSION = 1

    /** [picture] (a JPEG) with [reading] in it; [picture] itself where it cannot be put in. */
    fun with(picture: ByteArray, reading: Reading): ByteArray {
        if (picture.size < 4 || picture[0] != 0xFF.toByte() || picture[1] != 0xD8.toByte()) return picture
        val head = ByteArrayOutputStream(); val check = check(picture)
        head.write(VERSION); for (k in 3 downTo 0) head.write((check shr (8 * k)).toInt() and 255)
        head.write(reading.inks.size)
        for (q in reading.inks) { if (q.size != 8) return picture; for (v in q) { head.write((v shr 8) and 255); head.write(v and 255) } }
        val all = head.toByteArray() + reading.jpeg
        val room = MOST - NAME.size - 4
        val parts = (all.size + room - 1) / room
        if (reading.inks.size > 255 || parts > 255) return picture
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

    /** The application segments at the head of a JPEG: where each begins and ends, and whether it is one of [with]'s. */
    private fun segments(picture: ByteArray): List<Triple<Int, Int, Boolean>> {
        val out = ArrayList<Triple<Int, Int, Boolean>>()
        if (picture.size < 4 || u16(picture, 0) != 0xFFD8) return out
        var at = 2
        while (at + 4 <= picture.size && u16(picture, at) in 0xFFE0..0xFFEF) {
            val length = u16(picture, at + 2); val end = at + 2 + length
            if (length < 2 || end > picture.size) break
            out.add(Triple(at, end, u16(picture, at) == 0xFF00 + APP11 && length >= 6 + NAME.size && NAME.indices.all { picture[at + 4 + it] == NAME[it] }))
            at = end
        }
        return out
    }

    /** [picture] without what it carries, for an engine that reads the picture as it is: nothing of it is sent. */
    fun bare(picture: ByteArray): ByteArray {
        val own = segments(picture).filter { it.third }
        if (own.isEmpty()) return picture
        val out = ByteArrayOutputStream(picture.size); var at = 0
        for ((from, end, _) in own) { out.write(picture, at, from - at); at = end }
        out.write(picture, at, picture.size - at)
        return out.toByteArray()
    }

    /** What [picture] carries, or null when it carries nothing (or not all of it). */
    fun of(picture: ByteArray): Reading? {
        val got = ByteArrayOutputStream(); var next = 1; var parts = 0
        for ((at, end, own) in segments(picture)) if (own) {
            val body = at + 4
            val k = picture[body + NAME.size].toInt() and 255; val of = picture[body + NAME.size + 1].toInt() and 255; val n = u16(picture, body + NAME.size + 2)
            if (k != next || (parts != 0 && of != parts) || body + NAME.size + 4 + n > end) return null
            parts = of; next++; got.write(picture, body + NAME.size + 4, n)
        }
        if (parts == 0 || next != parts + 1) return null
        val b = got.toByteArray()
        if (b.size < 6 || b[0].toInt() != VERSION) return null
        if (((u16(b, 1).toLong() shl 16) or u16(b, 3).toLong()) != check(bare(picture))) return null
        val n = b[5].toInt() and 255; val from = 6 + n * 16
        if (from >= b.size) return null
        val inks = List(n) { k -> IntArray(8) { val i = 6 + k * 16 + it * 2; ((b[i].toInt() shl 8) or (b[i + 1].toInt() and 255)).toShort().toInt() } }
        return Reading(b.copyOfRange(from, b.size), inks)
    }

    private fun check(b: ByteArray): Long = java.util.zip.CRC32().also { it.update(b) }.value
}
