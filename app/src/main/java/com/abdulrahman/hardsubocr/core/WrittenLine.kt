package com.abdulrahman.hardsubocr.core

/**
 * 3.0.59: a line of an ASS script as it is edited: its words, a sign of one character in place of what is between braces among
 * them, and what is between braces before its first letter apart ([lead]). So the cursor goes over a tag in one step, deletes it
 * whole, and a tag of Latin letters never scatters the words of an Arabic line. What is typed between braces becomes a sign as its
 * brace is shut.
 */
class WrittenLine private constructor(val text: String, val lead: String, private val signs: Signs, private val tagged: Boolean) {
    /** What each sign stands for. The same braces have the same sign, for as long as one line is edited. */
    class Signs {
        private val of = HashMap<String, Char>()
        private val by = HashMap<Char, String>()
        private var next = FIRST
        operator fun get(c: Char): String? = if (c in FIRST..LAST) by[c] else null
        internal fun sign(braces: String, taken: String): Char = of.getOrPut(braces) {
            while (next < LAST && taken.indexOf(next) >= 0) next++
            next.also { by[it] = braces; if (next < LAST) next++ }
        }
        internal val full: Boolean get() = next >= LAST - 200
        internal fun clear() { of.clear(); by.clear(); next = FIRST }
    }

    /** The line as it is in its file. */
    val raw: String by lazy { lead + expand(text) }
    /** The letters alone. */
    val words: String by lazy { if (text.none { signs[it] != null }) text else text.filter { signs[it] == null } }
    /** What the sign [c] stands for; null: a letter. */
    fun braces(c: Char): String? = signs[c]
    private fun expand(t: String): String = if (t.none { signs[it] != null }) t else buildString(t.length + 32) { for (c in t) append(signs[c] ?: c) }

    /** Where in [raw] the place [at] of [text] is: after [lead], before the braces that begin there. */
    fun toRaw(at: Int): Int { var n = lead.length; for (k in 0 until at.coerceIn(0, text.length)) n += signs[text[k]]?.length ?: 1; return n }
    /** What the keyboard has made of [text], as it would be in the file. */
    fun rawOf(now: String): String = lead + expand(now)
    /** The place [at] of what the keyboard has made of [text], in [raw] as it is then: braces that were just shut count as they are written. */
    fun typedToRaw(now: String, at: Int): Int { var n = lead.length; for (k in 0 until at.coerceIn(0, now.length)) n += signs[now[k]]?.length ?: 1; return n }
    /** And back: a place inside braces is the one before them. */
    fun fromRaw(at: Int): Int {
        var n = lead.length
        if (at <= n) return 0
        for (k in text.indices) { val long = signs[text[k]]?.length ?: 1; if (at < n + long) return k; n += long }
        return text.length
    }

    /** How many letters are before the place [at] of [text]. */
    fun letters(at: Int): Int = (0 until at.coerceIn(0, text.length)).count { signs[text[it]] == null }
    /** The place of [text] after [n] letters; [after] the signs that stand there, or before them. */
    fun place(n: Int, after: Boolean): Int {
        var left = n
        var k = 0
        while (k < text.length) {
            val sign = signs[text[k]] != null
            if (left <= 0 && !(sign && after)) break
            if (!sign) left--
            k++
        }
        return k
    }

    /** The signs of [text], where they are. */
    fun signsAt(): List<Int> = text.indices.filter { signs[text[it]] != null }

    /** [now] is what the field holds after a touch of the keyboard; braces that are whole in it become signs. */
    fun typed(now: String): WrittenLine {
        if (now == text) return this
        if (!tagged) return WrittenLine(now, "", signs, false)
        var first = lead
        val sb = StringBuilder(now.length)
        var from = 0
        fun words(to: Int) {
            // (from one sign to the next: what is written before a sign is never shut by that sign's own brace)
            val part = now.substring(from, to)
            var i = 0
            while (i < part.length) {
                val end = if (part[i] == '{') part.indexOf('}', i) else -1
                if (end < 0) { sb.append(part[i]); i++; continue }
                put(part.substring(i, end + 1), sb, now) { first += it }
                i = end + 1
            }
        }
        for (k in now.indices) { val b = signs[now[k]] ?: continue; words(k); put(b, sb, now) { first += it }; from = k + 1 }
        words(now.length)
        return WrittenLine(sb.toString(), first, signs, true)
    }

    /** At the beginning braces go with those before the first letter; after a sign they are one with it. */
    private inline fun put(braces: String, sb: StringBuilder, taken: String, lead: (String) -> Unit) {
        if (sb.isEmpty()) { lead(braces); return }
        val last = signs[sb.last()]
        if (last != null) { sb.setLength(sb.length - 1); sb.append(signs.sign(last + braces, taken)) } else sb.append(signs.sign(braces, taken))
    }

    companion object {
        private const val FIRST = '\uE000'
        private const val LAST = '\uF8FF'

        /** [tags] null: a format without them, whose text is what it is. */
        fun of(raw: String, tags: Signs?): WrittenLine {
            if (tags == null) return WrittenLine(raw, "", Signs(), false)
            if (tags.full) tags.clear()
            return WrittenLine("", "", tags, true).typed(raw)
        }
    }
}
