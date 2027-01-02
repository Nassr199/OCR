package com.abdulrahman.hardsubocr.core

/**
 * Lua's patterns (3.0.63), as its string library matches them (lstrlib.c): «%a», «[^}]-», «%b{}», «()»… Aegisub's scripts are
 * written with them; one that is brought over here keeps its own patterns, and so does what they did. They are matched over the
 * letters of a text rather than its bytes.
 */
internal class LuaPattern(private val p: String) {
    /** What a pattern found: [from] until [end]; [groups]: what its brackets hold, or, if it has none, all of it. */
    class Found(val from: Int, val end: Int, val groups: List<String>) { val first: String get() = groups[0] }

    private val anchored = p.startsWith("^")

    private inner class Run(val s: String) {
        val starts = IntArray(MOST); val lengths = IntArray(MOST); var level = 0
        fun groups(from: Int, end: Int): List<String> = if (level == 0) listOf(s.substring(from, end)) else List(level) { k -> s.substring(starts[k], starts[k] + lengths[k]) }

        private fun classEnd(at: Int): Int {
            var i = at
            if (i >= p.length) error("malformed pattern (ends with '%')")
            when (p[i++]) {
                '%' -> { if (i >= p.length) error("malformed pattern (ends with '%')"); return i + 1 }
                '[' -> {
                    if (i < p.length && p[i] == '^') i++
                    do { // (a bracket right at its beginning is one of the set)
                        if (i >= p.length) error("malformed pattern (missing ']')")
                        if (p[i++] == '%') i++
                    } while (i >= p.length || p[i] != ']')
                    return i + 1
                }
                else -> return i
            }
        }

        private fun set(c: Char, from: Int, last: Int): Boolean {
            var i = from + 1; var yes = true
            if (p[i] == '^') { yes = false; i++ }
            while (i < last) {
                if (p[i] == '%') { i++; if (kind(c, p[i])) return yes; i++ }
                else if (i + 2 < last && p[i + 1] == '-') { if (c in p[i]..p[i + 2]) return yes; i += 3 }
                else { if (p[i] == c) return yes; i++ }
            }
            return !yes
        }

        private fun one(at: Int, pat: Int, end: Int): Boolean {
            if (at >= s.length) return false
            val c = s[at]
            return when (p[pat]) { '.' -> true; '%' -> kind(c, p[pat + 1]); '[' -> set(c, pat, end - 1); else -> p[pat] == c }
        }

        private fun open(): Int { for (k in level - 1 downTo 0) if (lengths[k] == OPEN) return k; error("invalid pattern capture") }

        fun match(at0: Int, pat0: Int): Int {
            var at = at0; var pat = pat0
            while (true) {
                if (pat == p.length) return at
                when (p[pat]) {
                    '(' -> {
                        starts[level] = at; lengths[level] = OPEN; level++
                        val r = match(at, pat + 1); if (r < 0) level--
                        return r
                    }
                    ')' -> {
                        val k = open(); lengths[k] = at - starts[k]
                        val r = match(at, pat + 1); if (r < 0) lengths[k] = OPEN
                        return r
                    }
                    '$' -> if (pat + 1 == p.length) return if (at == s.length) at else -1
                    '%' -> if (pat + 1 < p.length) when (val c = p[pat + 1]) {
                        'b' -> {
                            if (at >= s.length || s[at] != p[pat + 2]) return -1
                            val b = p[pat + 2]; val e = p[pat + 3]; var open = 1; var i = at + 1; var end = -1
                            while (i < s.length) { if (s[i] == e) { if (--open == 0) { end = i + 1; break } } else if (s[i] == b) open++; i++ }
                            if (end < 0) return -1
                            at = end; pat += 4; continue
                        }
                        in '1'..'9' -> {
                            val k = c - '1'; if (k >= level || lengths[k] == OPEN) error("invalid capture index")
                            if (!s.regionMatches(at, s, starts[k], lengths[k]) || at + lengths[k] > s.length) return -1
                            at += lengths[k]; pat += 2; continue
                        }
                    }
                }
                val end = classEnd(pat); val more = p.getOrNull(end)
                when (more) {
                    '?' -> { if (one(at, pat, end)) { val r = match(at + 1, end + 1); if (r >= 0) return r }; pat = end + 1 }
                    '*', '+' -> {
                        val least = if (more == '+') 1 else 0
                        var n = 0; while (one(at + n, pat, end)) n++
                        while (n >= least) { val r = match(at + n, end + 1); if (r >= 0) return r; n-- }
                        return -1
                    }
                    '-' -> while (true) { val r = match(at, end + 1); if (r >= 0) return r; if (one(at, pat, end)) at++ else return -1 }
                    else -> { if (!one(at, pat, end)) return -1; at++; pat = end }
                }
            }
        }
    }

    /** The first place in [s], [from] on, that is as the pattern says. */
    fun find(s: String, from: Int = 0): Found? {
        val r = Run(s); var at = from
        do { r.level = 0; val e = r.match(at, if (anchored) 1 else 0); if (e >= 0) return Found(at, e, r.groups(at, e)); at++ } while (at <= s.length && !anchored)
        return null
    }

    /** One after another. (As in Lua a «^» here stands for itself; none of the scripts' has one.) */
    fun all(s: String): Sequence<Found> = sequence {
        var at = 0
        while (at <= s.length) { val f = find(s, at) ?: break; yield(f); at = if (f.end == f.from) f.end + 1 else f.end }
    }

    /** [s] with [to] in place of all that is as the pattern says; null: that one stays as it is. */
    inline fun replace(s: String, to: (Found) -> String?): Pair<String, Int> {
        val out = StringBuilder(); var at = 0; var n = 0
        while (at <= s.length) {
            val f = here(s, at)
            if (f != null) { n++; out.append(to(f) ?: s.substring(f.from, f.end)) }
            if (f != null && f.end > at) at = f.end else { if (at < s.length) out.append(s[at]); at++ }
            if (starts) break
        }
        if (at < s.length) out.append(s, at, s.length)
        return out.toString() to n
    }
    @PublishedApi internal val starts: Boolean get() = anchored
    @PublishedApi internal fun here(s: String, at: Int): Found? { val r = Run(s); val e = r.match(at, if (anchored) 1 else 0); return if (e < 0) null else Found(at, e, r.groups(at, e)) }

    companion object {
        private const val MOST = 32; private const val OPEN = -1
        private val known = java.util.concurrent.ConcurrentHashMap<String, LuaPattern>()
        /** [p], kept for the next time. */
        fun of(p: String): LuaPattern = known.getOrPut(p) { if (known.size > 400) known.clear(); LuaPattern(p) }

        private fun kind(c: Char, k: Char): Boolean {
            val yes = when (k.lowercaseChar()) {
                'a' -> c in 'a'..'z' || c in 'A'..'Z'
                'd' -> c in '0'..'9'
                'l' -> c in 'a'..'z'
                'u' -> c in 'A'..'Z'
                's' -> c == ' ' || c in '\t'..'\r'
                'w' -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
                'x' -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
                'p' -> c in '!'..'/' || c in ':'..'@' || c in '['..'`' || c in '{'..'~'
                'c' -> c < ' ' || c == '\u007F'
                else -> return k == c
            }
            return if (k in 'A'..'Z') !yes else yes
        }

        /** [text] as a pattern that is that text and nothing else (HYDRA's «esc»). */
        fun plain(text: String): String = buildString { for (c in text) { if (c in "%()[].-+*?^$") append('%'); append(c) } }
    }
}

/** Lua's `s:match(p)`: what the pattern's first bracket holds, or all it found; null: nothing. */
internal fun String.lmatch(p: String): String? = LuaPattern.of(p).find(this)?.first
/** ...and all its brackets. */
internal fun String.lgroups(p: String): List<String>? = LuaPattern.of(p).find(this)?.groups
/** Lua's `s:gmatch(p)`. */
internal fun String.lall(p: String): Sequence<LuaPattern.Found> = LuaPattern.of(p).all(this)
/** Lua's `s:gsub(p, r)`: «%1» in [r] is what the pattern's first bracket holds, «%0» all of it. */
internal fun String.lsub(p: String, r: String): String = lsubn(p, r).first
internal fun String.lsubn(p: String, r: String): Pair<String, Int> {
    if ('%' !in r) return LuaPattern.of(p).replace(this) { r }
    return LuaPattern.of(p).replace(this) { f ->
        buildString {
            var i = 0
            while (i < r.length) {
                if (r[i] != '%' || i + 1 == r.length) { append(r[i++]); continue }
                when (val c = r[i + 1]) { '0' -> append(this@lsubn, f.from, f.end); in '1'..'9' -> append(f.groups[c - '1']); else -> append(c) }
                i += 2
            }
        }
    }
}
/** Lua's `s:gsub(p, function)`; null: that one stays. */
internal inline fun String.lsub(p: String, f: (List<String>) -> String?): String = LuaPattern.of(p).replace(this) { f(it.groups) }.first
