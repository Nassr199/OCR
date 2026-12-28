package com.abdulrahman.hardsubocr.core

/**
 * 3.0.59: the syllables of a line, sung one after another. Each begins where the one before it ends, as the players count them
 * (libass, ass_parse.c; Aegisub, ass_karaoke.cpp): {\k} turns its letters from the second colour to the first at once, {\kf} (and {\K},
 * the same) fills them with it for as long as it lasts, {\ko} does as {\k} and has no border before its time.
 */
object AssKaraoke {
    /** From the letter [at] to the next one's, [cs] hundredths of a second long; without letters (the next begins at the same one): a silence. */
    data class Part(val at: Int, val cs: Int)

    val KINDS = listOf("k", "kf", "ko")
    private val NAMES = arrayOf("k", "K", "kf", "ko", "kt")

    /** The kind of the first; null: the line has none. */
    fun kind(l: TagLine): String? = l.first("k", "K", "kf", "ko")?.let { if (it.name == "K") "kf" else it.name }

    fun parts(l: TagLine): List<Part> {
        val out = ArrayList<Part>()
        var sum = 0
        for (p in l.places) for (g in l.groups(p)) for (t in g.tags.orEmpty()) when (t.name) {
            // ({\k} without a number lasts a second)
            "k", "K", "kf", "ko" -> { val cs = (t.num(0) ?: 100.0).let { Math.round(it).toInt() }.coerceAtLeast(0); out.add(Part(p, cs)); sum += cs }
            // the next begins at this time, whenever the one before it ended
            "kt" -> { val gap = Math.round(t.num(0) ?: 0.0).toInt() - sum; if (gap > 0) { out.add(Part(p, gap)); sum += gap } }
        }
        return out
    }

    /** The line with these syllables and no others; [kind] null: with none. */
    fun written(l: TagLine, kind: String?, parts: List<Part>): TagLine = l.without(*NAMES).let { bare -> if (kind == null) bare else bare.put(parts.map { it.at to AssTag(kind, "${it.cs}") }) }

    /** Where the words begin. */
    fun words(plain: String): List<Int> = plain.indices.filter { !space(plain, it) && (it == 0 || space(plain, it - 1)) }
    private fun space(s: String, k: Int) = s[k].isWhitespace() || s[k] == '\u00A0' || s[k] in '\u200E'..'\u200F' || s[k] in '\u202A'..'\u202E' || s[k] in '\u2066'..'\u2069'

    /** Syllables that begin at [starts], [cs] together, each as long as it has letters. */
    fun even(plain: String, starts: List<Int>, cs: Int): List<Part> {
        val s = starts.ifEmpty { listOf(0) }
        val many = s.mapIndexed { k, a -> (a until s.getOrElse(k + 1) { plain.length }).count { plain[it].isLetterOrDigit() }.coerceAtLeast(1) }
        val sum = many.sum()
        var done = 0; var t = 0
        return s.mapIndexed { k, a -> done += many[k]; val end = Math.round(cs.toDouble() * done / sum).toInt(); Part(a, end - t).also { t = end } }
    }

    /** A new syllable from the letter [at] on; its time is taken from the one it was in, by its letters. */
    fun cut(plain: String, parts: List<Part>, at: Int): List<Part> {
        val k = parts.indexOfLast { it.at <= at }
        if (k < 0 || parts[k].at == at) return parts
        val end = parts.getOrNull(k + 1)?.at ?: plain.length
        val (a, b) = even(plain.substring(0, end), listOf(parts[k].at, at), parts[k].cs).let { it[0] to it[1] }
        return parts.toMutableList().also { it[k] = a; it.add(k + 1, b) }
    }
    /** The syllable [k] one with the one before it. */
    fun join(parts: List<Part>, k: Int): List<Part> = if (k !in 1 until parts.size) parts else parts.toMutableList().also { it[k - 1] = it[k - 1].copy(cs = it[k - 1].cs + it[k].cs); it.removeAt(k) }

    /** When each begins, and at last when the last one ends: hundredths of a second from the line's beginning. */
    fun times(parts: List<Part>): List<Int> { var t = 0; return listOf(0) + parts.map { t += it.cs; t } }
    /** The syllables at these times. */
    fun timed(parts: List<Part>, times: List<Int>): List<Part> = parts.mapIndexed { k, p -> p.copy(cs = (times[k + 1] - times[k]).coerceAtLeast(0)) }
}
