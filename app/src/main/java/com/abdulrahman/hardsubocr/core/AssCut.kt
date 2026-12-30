package com.abdulrahman.hardsubocr.core

/**
 * 3.0.59: a line of a script cut in two, two of them made one, and its words broken anew. The words go as in any subtitle ([SubEdit]);
 * how they look goes with them: where the line stands, what it is on its way to and what of it has been sung, all of which is told from
 * the line's own beginning, are what they were at every moment of the film.
 */
object AssCut {
    /** What is said once, of the whole line. */
    private val WHOLE = arrayOf("an", "a", "pos", "move", "org", "q", "clip", "iclip", "fe", "pbo")

    private fun marked(s: String) = s.any { it == Rtl.RLE || it == Rtl.PDF }
    private fun bare(s: String) = if (marked(s)) s.filterNot { it == Rtl.RLE || it == Rtl.PDF } else s
    private fun TagLine.text(marks: Boolean) = toString().let { if (marks) Rtl.embed(it) else it }

    /** A tag that tells of a time, as it is told [by] ms later than the line's beginning; the line was [long] ms. What is over by then is as it ended. */
    private fun later(t: AssTag, by: Int, long: Int): List<AssTag> = when (t.name) {
        "t" -> AssLine.change(t)?.let { c ->
            val always = c.t1 == 0 && c.t2 == 0
            val a = (if (always) 0 else c.t1) - by; val b = (if (always) long else c.t2) - by
            if (b <= 0) c.tags else listOf(AssLine.written(c.copy(t1 = a, t2 = b)))
        }
        "move" -> AssLine.move(TagLine.parse("{$t}"))?.let { m ->
            val always = m.t1 == 0 && m.t2 == 0
            val a = (if (always) 0 else m.t1) - by; val b = (if (always) long else m.t2) - by
            AssLine.run { if (b <= 0) place(NONE, m.to) else moves(NONE, m.copy(t1 = a, t2 = b)) }.groups(0).flatMap { it.tags.orEmpty() }
        }
        "fade" -> if (t.args.size != 7) null else listOf(AssTag("fade", "(" + t.args.take(3).joinToString(",") + "," + (3..6).joinToString(",") { "${(t.num(it) ?: 0.0).toInt() - by}" } + ")"))
        else -> null
    } ?: listOf(t)
    private val NONE = TagLine.parse("")

    /** [e] as two, at the letter [at] of its words, or where any subtitle would be cut ([SubEdit.splitPoint]); null: there is nowhere to. */
    fun split(e: SubEntry, at: Int?, style: AssStyle, styles: (String) -> AssStyle?): Pair<SubEntry, SubEntry>? {
        val marks = marked(e.text)
        var l = TagLine.parse(bare(e.text))
        val t = l.plain
        if (l.draws) return null
        val cut = SubEdit.splitPoint(t, at) ?: return null
        var a = cut; while (a > 0 && t[a - 1].isWhitespace()) a--
        var b = cut; while (b < t.length && t[b].isWhitespace()) b++
        if (t.substring(0, a).isBlank() || t.substring(b).isBlank()) return null
        val long = (e.endMs - e.startMs).toInt().coerceAtLeast(0)
        // of what is sung the second begins with a syllable of its own, at the time it is sung
        val kind = AssKaraoke.kind(l)
        if (kind != null) l = AssKaraoke.written(l, kind, AssKaraoke.cut(t, AssKaraoke.parts(l), b))
        val parts = AssKaraoke.parts(l)
        val sung = parts.filter { it.at < b }.sumOf { it.cs } * 10
        val first = t.substring(0, a).trim().length; val second = t.length - b
        // (at a hundredth of a second, as the times of a script are: what the second half still has to do of a tag is counted from there)
        val by = if (sung in 1 until long) sung else (long.toLong() * first / (first + second)).toInt().let { m -> AssTime.near(m.toLong()).toInt().takeIf { it in 1 until long } ?: m }
        val fade = AssLine.fade(l)

        var x = l.part(0, a).each { later(it, 0, long) }
        var y = l.part(b, t.length).each { later(it, by, long) }
        // (what stands over all of the line is said in both)
        val over = WHOLE.toSet()
        val whole = ArrayList<AssTag>()
        for (p in l.places) for (g in l.groups(p)) g.tags?.filterTo(whole) { it.name in over || it.name == "fade" && it.args.size == 7 }
        x = x.without("fad"); y = y.without("fad", "fade", *WHOLE)
        val inside = whole.filter { w -> (0 until a).none { p -> x.groups(p).any { g -> g.tags?.any { it.name == w.name } == true } } }
        x = x.begun(inside.flatMap { later(it, 0, long) })
        y = y.begun((whole + l.said(b, style, styles)).flatMap { later(it, by, long) })
        if (fade != null) { if (fade.first > 0) x = AssLine.faded(x, fade.first, 0); if (fade.second > 0) y = AssLine.faded(y, 0, fade.second) }
        if (kind != null) {
            val times = AssKaraoke.times(parts)
            val from = parts.indexOfFirst { it.at >= b }
            if (from >= 0 && times[from] * 10 != by) {
                // (nothing of the first was sung, or all of it at once)
                val starts = times.drop(from).map { (it - by / 10).coerceAtLeast(0) }
                val own = parts.drop(from).mapIndexed { k, p -> AssKaraoke.Part(p.at - b, starts[k + 1] - starts[k]) }
                y = AssKaraoke.written(y, kind, if (starts[0] > 0) listOf(AssKaraoke.Part(own[0].at, starts[0])) + own else own)
            }
        }
        val mid = e.startMs + by
        return e.copy(endMs = mid, text = x.text(marks)) to e.copy(startMs = mid, text = y.text(marks))
    }

    /** [a] and [b] after it as one, from the beginning of the first to the end of the second. */
    fun merge(a: SubEntry, b: SubEntry, sa: AssStyle, sb: AssStyle, styles: (String) -> AssStyle?): SubEntry {
        val end = maxOf(a.endMs, b.endMs)
        val marks = marked(a.text) || marked(b.text)
        val la = TagLine.parse(bare(a.text)); val lb = TagLine.parse(bare(b.text))
        if (la.plain.isBlank()) return b.copy(startMs = minOf(a.startMs, b.startMs), endMs = end)
        if (lb.plain.isBlank() || la.plain.trim() == lb.plain.trim() && !la.draws && !lb.draws) return a.copy(endMs = end)
        val by = (b.startMs - a.startMs).toInt()
        val fa = AssLine.fade(la); val fb = AssLine.fade(lb)
        val x = la.each { later(it, 0, (a.endMs - a.startMs).toInt()) }.without("fad")
        var y = lb.each { later(it, -by, (b.endMs - b.startMs).toInt()) }.without("fad", "fade", *WHOLE)
        // the second looks as it did, whatever the first has left open, and whatever style it is in
        val left = x.said(x.plain.length + 1, sa, styles).isNotEmpty()
        val other = sb.name != sa.name
        if (AssKaraoke.kind(lb) != null) (by / 10 - AssKaraoke.parts(la).sumOf { it.cs }).let { gap -> if (gap > 0) y = y.begun(listOf(AssTag("k", "$gap"))) }
        if (left || other) y = y.begun(listOf(AssTag("r", if (other) sb.name else "")))
        var all = x.part(0, x.plain.trimEnd().length).with("\n", y.part(y.plain.length - y.plain.trimStart().length, y.plain.length))
        if (fa != null || fb != null) all = AssLine.faded(all, fa?.first ?: 0, fb?.second ?: 0)
        return a.copy(endMs = end, text = all.text(marks))
    }

    /** Its words broken into lines anew by [f], which knows nothing of tags. */
    fun broken(raw: String, f: (String) -> String): String {
        val marks = marked(raw)
        val l = TagLine.parse(bare(raw))
        if (l.draws) return raw
        val now = f(l.plain)
        return if (now == l.plain) raw else l.spaced(now).text(marks)
    }
}
