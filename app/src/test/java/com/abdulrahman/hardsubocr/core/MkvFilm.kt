package com.abdulrahman.hardsubocr.core

import java.util.zip.Deflater

/** A Matroska film written part by part, as the format has them: its tracks, its clusters, its index and its counts. */
internal object MkvFilm {
    fun name(id: Long): ByteArray { var n = 4; while (n > 1 && id shr 8 * (n - 1) == 0L) n--; return ByteArray(n) { (id shr 8 * (n - 1 - it)).toByte() } }
    fun long(n: Long): ByteArray = ByteArray(8) { (n shr 8 * (7 - it)).toByte() }.also { it[0] = 1 }
    fun part(id: Long, vararg inside: ByteArray): ByteArray { val d = inside.fold(ByteArray(0)) { a, x -> a + x }; return name(id) + long(d.size.toLong()) + d }
    fun num(id: Long, v: Long) = part(id, ByteArray(8) { (v shr 8 * (7 - it)).toByte() })
    fun text(id: Long, t: String) = part(id, t.toByteArray())
    fun packed(t: ByteArray): ByteArray { val z = Deflater(); z.setInput(t); z.finish(); val o = ByteArray(t.size + 100); return o.copyOf(z.deflate(o)) }

    fun track(number: Int, codec: String, vararg more: ByteArray, type: Int = 17) = part(0xAE, num(0xD7, number.toLong()), num(0x73C5, 1000L + number), num(0x83, type.toLong()), text(0x86, codec), *more)
    val film = track(1, "V_MPEG4/ISO/AVC", type = 1)
    fun block(track: Int, at: Int, data: ByteArray) = byteArrayOf((0x80 or track).toByte(), (at shr 8).toByte(), at.toByte(), 0) + data
    fun picture(at: Int, size: Int = 40_000) = part(0xA3, block(1, at, ByteArray(size) { (it * 31).toByte() }))
    fun line(track: Int, at: Int, long: Int?, t: ByteArray, vararg more: ByteArray) = part(0xA0, part(0xA1, block(track, at, t)), if (long == null) ByteArray(0) else num(0x9B, long.toLong()), *more)
    fun line(track: Int, at: Int, long: Int?, t: String) = line(track, at, long, t.toByteArray())
    fun cluster(at: Long, vararg blocks: ByteArray) = part(0x1F43B675, num(0xE7, at), *blocks)

    /** The film: [clusters] after its head; with [index] and [counts], the places of the subtitles' lines and how many there are, as mkvmerge has them ([without]: a track the index lacks some lines of). */
    fun film(tracks: List<ByteArray>, clusters: List<ByteArray>, index: Boolean = false, counts: Map<Int, Int> = emptyMap(), files: ByteArray = ByteArray(0), writer: String = "a test", broken: Int = 0, open: Boolean = false, without: Int = 0): ByteArray {
        val info = part(0x1549A966, num(0x2AD7B1, 1_000_000), text(0x4D80, "libmatroska"), text(0x5741, writer))
        val list = part(0x1654AE6B, *tracks.toTypedArray())
        val tags = if (counts.isEmpty()) ByteArray(0) else part(0x1254C367, *counts.map { (t, n) ->
            part(0x7373, part(0x63C0, num(0x63C5, 1000L + t)), part(0x67C8, text(0x45A3, "NUMBER_OF_FRAMES"), text(0x4487, "$n")), part(0x67C8, text(0x45A3, "_STATISTICS_WRITING_APP"), text(0x4487, writer)))
        }.toTypedArray())
        fun seeks(tagsAt: Long, cuesAt: Long) = part(0x114D9B74, *listOf(0x1254C367L to tagsAt, 0x1C53BB6BL to cuesAt).map { (id, at) -> part(0x4DBB, part(0x53AB, name(id)), num(0x53AC, at)) }.toTypedArray())
        val head = seeks(0, 0).size + info.size + list.size + files.size
        var at = head.toLong(); val cues = ArrayList<ByteArray>()
        for (c in clusters) {
            // (the places of the groups, that is the lines, in the cluster)
            var k = 12 + 1 + 8 + 8; val stamp = (0 until 8).fold(0L) { v, x -> v shl 8 or (c[12 + 9 + x].toLong() and 0xFF) }
            while (k < c.size) {
                val n = (1 until 8).fold(0L) { v, x -> v shl 8 or (c[k + 1 + x].toLong() and 0xFF) }.toInt()
                if (c[k] == 0xA0.toByte()) { val b = k + 9 + 9; val t = c[b].toInt() and 0x7F; val rel = (c[b + 1].toInt() shl 8 or (c[b + 2].toInt() and 0xFF)); if (t != without || clusters.indexOf(c) % 4 != 3) cues.add(part(0xBB, num(0xB3, stamp + rel), part(0xB7, num(0xF7, t.toLong()), num(0xF1, at), num(0xF0, (k - 12 + if (cues.size == broken - 1) 7 else 0).toLong())))) }
                k += 9 + n
            }
            at += c.size
        }
        val places = if (index) part(0x1C53BB6B, *cues.toTypedArray()) else ByteArray(0)
        val body = seeks(if (tags.isEmpty()) 1L shl 50 else at + places.size, if (index) at else 1L shl 50) + info + list + files + clusters.fold(ByteArray(0)) { a, x -> a + x } + places + tags
        return part(0x1A45DFA3, text(0x4282, "matroska")) + name(0x18538067) + (if (open) byteArrayOf(1) + ByteArray(7) { -1 } else long(body.size.toLong())) + body
    }

    /** The head of an ASS track in the styles «حوار» and «لافتة». */
    const val HEAD = "[Script Info]\r\nScriptType: v4.00+\r\nPlayResX: 1280\r\nPlayResY: 720\r\n\r\n[V4+ Styles]\r\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\r\n" +
        "Style: حوار,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,1,2,10,10,30,1\r\nStyle: لافتة,Arial,40,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,1,8,10,10,30,1\r\n\r\n[Events]\r\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\r\nComment: 0,0:00:03.00,0:00:04.00,حوار,,0,0,0,,ملاحظة\r\n\u0000"
    fun file(n: String, kind: String, d: ByteArray) = part(0x61A7, text(0x466E, n), text(0x4660, kind), part(0x465C, d))
}
