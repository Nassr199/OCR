package com.abdulrahman.hardsubocr.core

import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile

/**
 * 3.0.59: what a font's file calls it (the «name» table of a .ttf, an .otf or each font of a .ttc): the names a script finds it
 * by, those libass looks at (ass_fontselect.c, get_font_info): the family's, the whole one, PostScript's.
 */
class FontFace(val families: List<String>, val full: List<String>, val postscript: String?, /** In a collection. */ val index: Int, val bold: Boolean, val italic: Boolean, /** It has the Arabic letters. */ val arabic: Boolean, /** And the Latin ones. */ val latin: Boolean = true) {
    /** The name it is shown and written by. */
    val family: String get() = families.firstOrNull() ?: full.firstOrNull() ?: postscript.orEmpty()
    fun called(name: String): Boolean = families.any { it.equals(name, true) } || full.any { it.equals(name, true) } || postscript.equals(name, true)
}

object FontNames {
    private interface Bytes { val size: Long; fun at(from: Long, n: Int): ByteArray? }

    fun of(data: ByteArray): List<FontFace> = read(object : Bytes {
        override val size = data.size.toLong()
        override fun at(from: Long, n: Int) = if (from < 0 || n < 0 || from + n > data.size) null else data.copyOfRange(from.toInt(), from.toInt() + n)
    })

    fun of(path: String): List<FontFace> = runCatching {
        RandomAccessFile(path, "r").use { f ->
            read(object : Bytes {
                override val size = f.length()
                override fun at(from: Long, n: Int): ByteArray? {
                    if (from < 0 || n < 0 || from + n > size) return null
                    val b = ByteArray(n)
                    f.seek(from); f.readFully(b)
                    return b
                }
            })
        }
    }.getOrDefault(emptyList())

    /** The font that lies in [src] from [start] on, [long] bytes of it: only what says what it is, is read. */
    fun of(src: com.abdulrahman.hardsubocr.core.Bytes, start: Long, long: Long): List<FontFace> = read(object : Bytes {
        override val size = long
        override fun at(from: Long, n: Int): ByteArray? {
            if (from < 0 || n < 0 || from + n > size) return null
            val b = ByteArray(n); var k = 0
            while (k < n) { val r = src.read(start + from + k, b, k, n - k); if (r <= 0) return null; k += r }
            return b
        }
    })

    private fun ByteArray.u16(k: Int) = (this[k].toInt() and 0xFF shl 8) or (this[k + 1].toInt() and 0xFF)
    private fun ByteArray.u32(k: Int) = (u16(k).toLong() shl 16) or u16(k + 2).toLong()

    private fun read(b: Bytes): List<FontFace> = runCatching {
        val h = b.at(0, 12) ?: return emptyList()
        if (String(h, 0, 4, Charsets.ISO_8859_1) != "ttcf") return listOfNotNull(face(b, 0, 0))
        val n = h.u32(8).toInt().coerceIn(0, 64)
        val at = b.at(12, 4 * n) ?: return emptyList()
        (0 until n).mapNotNull { face(b, at.u32(4 * it), it) }
    }.getOrDefault(emptyList())

    private fun face(b: Bytes, from: Long, index: Int): FontFace? {
        val h = b.at(from, 12) ?: return null
        if (h.u32(0) !in setOf(0x00010000L, 0x4F54544FL, 0x74727565L)) return null
        val n = h.u16(4)
        val dir = b.at(from + 12, 16 * n) ?: return null
        fun table(tag: String): Pair<Long, Int>? = (0 until n).firstOrNull { String(dir, 16 * it, 4, Charsets.ISO_8859_1) == tag }?.let { dir.u32(16 * it + 8) to dir.u32(16 * it + 12).toInt() }
        val (at, size) = table("name") ?: return null
        val t = b.at(at, size.coerceAtMost(1 shl 20)) ?: return null
        val strings = t.u16(4)
        // (of a name in several languages, English comes first)
        val names = HashMap<Int, ArrayList<Pair<Int, String>>>()
        for (k in 0 until t.u16(2)) {
            val r = 6 + 12 * k
            if (r + 12 > t.size) break
            val platform = t.u16(r); val id = t.u16(r + 6)
            if (id != 1 && id != 4 && id != 6 && id != 16) continue
            val len = t.u16(r + 8); val off = strings + t.u16(r + 10)
            if (off + len > t.size) continue
            val s = when (platform) {
                3, 0 -> String(t, off, len, Charsets.UTF_16BE)
                1 -> if (t.u16(r + 2) == 0) String(t, off, len, Charsets.ISO_8859_1) else continue
                else -> continue
            }.trim { it <= ' ' }
            if (s.isEmpty()) continue
            val rank = if (platform == 3 && t.u16(r + 4) == 0x409) 0 else if (platform == 3) 2 else 1
            names.getOrPut(id) { ArrayList() }.add(rank to s)
        }
        fun all(id: Int) = names[id].orEmpty().sortedBy { it.first }.map { it.second }
        val families = (all(1) + all(16)).distinct()
        val os2 = table("OS/2")?.let { b.at(it.first, it.second.coerceAtMost(96)) }
        val weight = os2?.takeIf { it.size >= 6 }?.u16(4) ?: 400
        val style = os2?.takeIf { it.size >= 64 }?.u16(62) ?: 0
        // (bit 13 of the ranges it says it is for; where it says nothing, its letters are looked for)
        val arabic = os2?.takeIf { it.size >= 46 }?.let { it.u32(42) and (1L shl 13) != 0L } ?: false
        val latin = os2?.takeIf { it.size >= 46 }?.let { it.u32(42) and 1L != 0L } ?: true
        if (families.isEmpty() && names[4] == null && names[6] == null) return null
        return FontFace(families, all(4).distinct(), all(6).firstOrNull(), index, weight >= 600 || style and 0x20 != 0, style and 1 != 0, arabic, latin)
    }
}

/** The fonts inside an ASS script («[Fonts]»): written in the letters from «!» on, six bits in each (libass, decode_font; Aegisub, ass_attachment.cpp). */
object AssFonts {
    class Inside(val name: String, val data: ByteArray)

    fun read(footer: String?): List<Inside> {
        if (footer == null || !footer.contains("[Fonts]", true)) return emptyList()
        val out = ArrayList<Inside>()
        var here = false
        var name: String? = null
        val text = StringBuilder()
        fun end() { name?.let { n -> decode(text)?.let { out.add(Inside(n, it)) } }; name = null; text.setLength(0) }
        for (l in footer.lineSequence()) {
            val t = l.trim()
            when {
                heading(t) -> { end(); here = t.equals("[Fonts]", true) }
                !here -> {}
                t.startsWith("fontname:", true) -> { end(); name = t.substring(9).trim() }
                name != null -> text.append(t)
            }
        }
        end()
        return out
    }

    /** A section begins. (A line of a font may be between such brackets as well: it has no small letters and no spaces.) */
    private fun heading(t: String) = t.startsWith('[') && t.endsWith(']') && t.length in 3..39 && (t.any { it > '`' || it == ' ' } || t == "[FONTS]" || t == "[GRAPHICS]" || t == "[EVENTS]")

    private fun decode(s: CharSequence): ByteArray? {
        if (s.isEmpty() || s.length % 4 == 1) return null
        val out = ByteArrayOutputStream(s.length * 3 / 4 + 3)
        var k = 0
        while (k < s.length) {
            val n = minOf(4, s.length - k)
            var v = 0
            for (i in 0 until n) v = v or ((s[k + i].code - 33 and 63) shl 6 * (3 - i))
            out.write(v shr 16 and 0xFF)
            if (n >= 3) out.write(v shr 8 and 0xFF)
            if (n >= 4) out.write(v and 0xFF)
            k += 4
        }
        return out.toByteArray()
    }

    /**
     * What is after the lines of a script ([footer]) with [add] among its fonts, a name and what is in the file, and without those there that [gone]
     * says; every other part of it as it is written. Null: nothing is left.
     */
    fun with(footer: String?, add: List<Pair<String, ByteArray>>, gone: (String, ByteArray) -> Boolean): String? {
        val before = StringBuilder(); val fonts = StringBuilder(); val rest = StringBuilder()
        val one = StringBuilder()
        var there: Boolean? = null
        fun end() { if (one.isNotEmpty()) { if (read("[Fonts]\n$one").none { gone(it.name, it.data) }) fonts.append(one.trimEnd('\n')).append('\n'); one.setLength(0) } }
        for (l in footer.orEmpty().lineSequence()) {
            val t = l.trim()
            if (heading(t)) {
                end()
                if (t.equals("[Fonts]", true)) { there = true; continue }
                if (there == true) there = false
            }
            when {
                there == true -> { if (t.startsWith("fontname:", true)) end(); if (t.isNotEmpty()) one.append(l).append('\n') }
                there == null -> before.append(l).append('\n')
                else -> rest.append(l).append('\n')
            }
        }
        end()
        for ((n, d) in add) fonts.append(write(n, d))
        return listOf(before.trim('\n'), if (fonts.isEmpty()) "" else "[Fonts]\n${fonts.trimEnd('\n')}", rest.trim('\n')).filter { it.isNotEmpty() }.joinToString("\n\n").ifEmpty { null }
    }

    /** The name a font's file has in a script: Aegisub's way («_0» before «.ttf»: what SSA says of its letters). */
    fun named(file: String): String = file.replace(' ', '_').let { if (it.endsWith(".ttf", true)) it.dropLast(4) + "_0.ttf" else it }

    /** As it is written in a script: its name, then lines of eighty letters. */
    fun write(name: String, data: ByteArray): String {
        val sb = StringBuilder(data.size * 4 / 3 + data.size / 60 + name.length + 16)
        sb.append("fontname: ").append(name).append('\n')
        var across = 0
        fun put(v: Int) { if (across == 80) { sb.append('\n'); across = 0 }; sb.append((v + 33).toChar()); across++ }
        var k = 0
        while (k < data.size) {
            val n = minOf(3, data.size - k)
            fun b(i: Int) = if (i < n) data[k + i].toInt() and 0xFF else 0
            val v = b(0) shl 16 or (b(1) shl 8) or b(2)
            for (i in 0..n) put(v shr 6 * (3 - i) and 63)
            k += 3
        }
        return sb.append('\n').toString()
    }
}
