package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: when the first picture of an MP4 is shown.
 *
 * With B-frames the pictures of an MP4 are stamped a frame or two late, and the file's edit list takes that back. Players
 * follow it, and Android's own reader does from Android 10 on; Android 8 and 9 give the stamps as they stand in the file, and
 * every line would come out as much too late (42 ms in one of the episodes the engine is measured on, 83 in another). So the
 * time the reader gives for the first picture is held against the file's own word ([late]).
 */
object Mp4Clock {
    /** [n] bytes of the file from [at] on; fewer at its end. */
    fun interface Bytes { fun at(at: Long, n: Int): ByteArray }

    /** The first picture of the video, in microseconds: its stamp, what the edit list takes off it, the wait it puts before it. */
    class First(val stampUs: Long, val cutUs: Long, val waitUs: Long) {
        /** When players show it. Below 0: it lies before the video's beginning, as after a cut between two key frames. */
        val shownUs: Long get() = stampUs - cutUs + waitUs
    }

    /**
     * How much later than players the reader is that gives [givenUs] for the [first] picture; 0 for one that follows the
     * file, for a file with nothing to follow, and where what it gives is none of the ways a reader can go wrong.
     */
    fun late(first: First?, givenUs: Long): Long {
        if (first == null || near(givenUs, first.shownUs)) return 0
        val cut = first.stampUs - first.cutUs
        return if (near(givenUs, first.stampUs) || near(givenUs, cut) || near(givenUs, maxOf(0, cut))) givenUs - first.shownUs else 0
    }

    private fun near(a: Long, b: Long) = Math.abs(a - b) <= NEAR

    /** The first picture of the first video track of an MP4 or MOV of [size] bytes; null for another kind of file, or one that does not say. */
    fun first(size: Long, bytes: Bytes): First? = runCatching { File(size, bytes).first() }.getOrNull()

    /** A box: its kind, and where its content starts and ends. */
    private class Box(val type: String, val from: Long, val end: Long)

    private class File(val size: Long, val bytes: Bytes) {
        fun first(): First? {
            var n = 0
            for (b in boxes(0, size)) {
                if (n++ == 0 && b.type !in OPENING) return null
                if (b.type == "moov") return movie(b)
            }
            return null
        }

        private fun movie(moov: Box): First? {
            var movieScale = 0L
            for (b in boxes(moov.from, moov.end)) when (b.type) {
                // version 1 has its two dates in eight bytes each
                "mvhd" -> movieScale = int(b, if (int(b, 0) ushr 24 == 1L) 20 else 12)
                "trak" -> track(b, movieScale)?.let { return it }
            }
            return null
        }

        /** Null for a track of sound or text; what is not told of a video's makes [read] end with null. */
        private fun track(trak: Box, movieScale: Long): First? {
            val inside = boxes(trak.from, trak.end).associateBy { it.type }
            val media = boxes(inside.getValue("mdia").from, inside.getValue("mdia").end).associateBy { it.type }
            if (text(media.getValue("hdlr").from + 8) != "vide") return null
            val scale = media.getValue("mdhd").let { int(it, if (int(it, 0) ushr 24 == 1L) 20 else 12) }
            val table = boxes(media.getValue("minf").from, media.getValue("minf").end).first { it.type == "stbl" }
            val lists = boxes(table.from, table.end).associateBy { it.type }
            // a fragmented file keeps its pictures' times elsewhere
            require(scale > 0 && int(lists.getValue("stts"), 4) > 0)
            // the first picture is decoded at 0, and shown so much later
            val stamp = lists["ctts"]?.let { if (int(it, 4) > 0) int(it, 12).toInt().toLong() else 0 } ?: 0
            var cut = 0L; var wait = 0L
            val edits = inside["edts"]?.let { e -> boxes(e.from, e.end).firstOrNull { it.type == "elst" } }
            if (edits != null) {
                val wide = int(edits, 0) ushr 24 == 1L; val each = if (wide) 20 else 12
                val count = int(edits, 4)
                for (k in 0 until minOf(2L, count).toInt()) {
                    val at = 8 + k * each
                    val length = if (wide) long(edits, at) else int(edits, at)
                    val from = if (wide) long(edits, at + 8) else int(edits, at + 4).toInt().toLong()
                    if (from >= 0) { cut = from; break }
                    // an empty edit: nothing is shown for its length
                    if (k == 0 && movieScale > 0) wait = us(length, movieScale)
                }
            }
            return First(us(stamp, scale), us(cut, scale), wait)
        }

        private fun us(t: Long, scale: Long): Long = Math.round(t * 1e6 / scale)

        private fun boxes(from: Long, end: Long): Sequence<Box> = sequence {
            var at = from; var n = 0
            while (at + 8 <= end && n++ < MOST) {
                val head = bytes.at(at, 16)
                if (head.size < 8) break
                var long = number(head, 0, 4); var skip = 8
                if (long == 1L) { long = number(head, 8, 8); skip = 16 } else if (long == 0L) long = end - at
                if (long < skip || at + long > end) break
                yield(Box(String(head, 4, 4, Charsets.ISO_8859_1), at + skip, at + long))
                at += long
            }
        }

        private fun number(b: ByteArray, from: Int, n: Int): Long { var v = 0L; for (i in from until from + n) v = v shl 8 or (b[i].toLong() and 255); return v }
        private fun read(b: Box, at: Int, n: Int): Long { require(b.from + at + n <= b.end); return number(bytes.at(b.from + at, n), 0, n) }
        private fun int(b: Box, at: Int): Long = read(b, at, 4)
        private fun long(b: Box, at: Int): Long = read(b, at, 8)
        private fun text(at: Long): String = String(bytes.at(at, 4), Charsets.ISO_8859_1)
    }

    private val OPENING = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "pnot", "styp")
    private const val NEAR = 1500L    // µs: how far two roundings of one time lie apart at the most
    private const val MOST = 100_000  // boxes looked through on one level
}
