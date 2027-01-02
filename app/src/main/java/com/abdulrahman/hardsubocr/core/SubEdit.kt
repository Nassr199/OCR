package com.abdulrahman.hardsubocr.core

/**
 * 3.0.26: the editor's operations on a subtitle, as pure functions over its cues (the editor keeps the
 * list and its undo history). Times are in ms; a cue never ends before it starts.
 */
object SubEdit {
    /** A cue and the one after it as one: their times from the first's start to the second's end, the text of both. */
    fun mergeNext(list: List<SubEntry>, i: Int): List<SubEntry> {
        if (i !in 0 until list.size - 1) return list
        val a = list[i]
        val b = list[i + 1]
        val text = when {
            a.text.isBlank() -> b.text
            b.text.isBlank() || a.text.trim() == b.text.trim() -> a.text
            else -> a.text.trimEnd() + "\n" + b.text.trimStart()
        }
        return list.toMutableList().apply {
            this[i] = a.copy(endMs = maxOf(a.endMs, b.endMs), text = text)
            removeAt(i + 1)
        }
    }

    /**
     * A cue as two: at [at] in its text if given (the cursor), else at its middle line break, else at the
     * space nearest the middle. Its time is shared in proportion to the letters of each part.
     */
    fun split(list: List<SubEntry>, i: Int, at: Int? = null): List<SubEntry> {
        if (i !in list.indices) return list
        val e = list[i]
        val t = e.text
        val cut = splitPoint(t, at) ?: return list
        val first = t.substring(0, cut).trim()
        val second = t.substring(cut).trim()
        if (first.isEmpty() || second.isEmpty()) return list
        val dur = e.endMs - e.startMs
        val mid = e.startMs + dur * first.length / (first.length + second.length)
        return list.toMutableList().apply {
            this[i] = e.copy(endMs = mid, text = first)
            add(i + 1, e.copy(startMs = mid, text = second))
        }
    }

    internal fun splitPoint(t: String, at: Int?): Int? {
        if (at != null && at in 1 until t.length) return at
        val breaks = t.indices.filter { t[it] == '\n' }
        if (breaks.isNotEmpty()) return breaks[(breaks.size - 1) / 2]
        val spaces = t.indices.filter { t[it] == ' ' }
        if (spaces.isEmpty()) return null
        return spaces.minByOrNull { kotlin.math.abs(it - t.length / 2) }
    }

    /** A new empty cue after [i]: from its end, 1.5 s or up to the next cue. */
    fun insertAfter(list: List<SubEntry>, i: Int): List<SubEntry> {
        val start = if (i in list.indices) list[i].endMs else 0L
        val next = list.getOrNull(i + 1)?.startMs
        val end = if (next != null && next - start >= 300) minOf(start + 1500, next) else start + 1500
        // the new line takes the style of the one it follows (an ASSA event's style, a cue's region), not its text
        val info = list.getOrNull(i)?.info
        return list.toMutableList().apply { add(if (i in list.indices) i + 1 else 0, SubEntry(start, end, "", info)) }
    }

    /**
     * 3.0.36: Subtitle Edit's «insert new subtitle at video position» (WaveformInsertAtPosition): an
     * empty line from the video's place, [newMs] long (its NewEmptyDefaultMs, 2 s), in its place by
     * start time; cut [minGapMs] (MinimumBetweenLines, 24 ms) before the next line when that one starts
     * inside it and more than 200 ms after it. The new line's index and the list.
     */
    fun insertAt(list: List<SubEntry>, atMs: Long, newMs: Long = 2000, minGapMs: Long = 24): Pair<Int, List<SubEntry>> {
        val start = atMs.coerceAtLeast(0)
        var e = SubEntry(start, start + newMs, "")
        var idx = list.indexOfFirst { start < it.startMs }
        if (idx < 0) idx = list.size
        val next = list.getOrNull(idx)
        if (next != null && next.startMs < e.endMs && next.startMs > e.startMs + 200) e = e.copy(endMs = next.startMs - minGapMs)
        // the style of the line before it (Subtitle Edit's SetDefaultAssaStyleForNewParagraph keeps the nearest line's)
        val near = list.getOrNull(idx - 1) ?: next
        if (near?.info != null) e = e.copy(info = CueInfo(extra = near.info.extra, region = near.info.region))
        return idx to list.toMutableList().apply { add(idx, e) }
    }

    fun delete(list: List<SubEntry>, i: Int): List<SubEntry> =
        if (i in list.indices) list.toMutableList().apply { removeAt(i) } else list

    const val MIN_GAP_MS = 24L
    const val MAX_LINE_LENGTH = 42
    const val OPTIMAL_CPS = 15.0
    const val MAX_CPS = 25.0
    const val MIN_DISPLAY_MS = 1000L
    const val MAX_DISPLAY_MS = 7000L

    /** A new empty cue before [i]: up to 1.5 s ending [minGapMs] before [i], without overlapping [i - 1]. */
    fun insertBefore(list: List<SubEntry>, i: Int, defaultMs: Long = 1500, minGapMs: Long = MIN_GAP_MS): List<SubEntry> {
        val target = list.getOrNull(i) ?: return insertAfter(list, -1)
        val end = (target.startMs - minGapMs).coerceAtLeast(0)
        val prevEnd = list.getOrNull(i - 1)?.endMs?.let { it + minGapMs } ?: 0L
        val start = maxOf(prevEnd, (end - defaultMs).coerceAtLeast(0)).coerceAtMost(end)
        val info = target.info?.let { CueInfo(extra = it.extra, region = it.region) }
        return list.toMutableList().apply { add(i, SubEntry(start, end, "", info)) }
    }

    /** New times for [i], kept in order (the end not before the start, nothing below zero). */
    fun retime(list: List<SubEntry>, i: Int, startMs: Long, endMs: Long): List<SubEntry> {
        if (i !in list.indices) return list
        val s = startMs.coerceAtLeast(0)
        val e = endMs.coerceAtLeast(s)
        return list.toMutableList().apply { this[i] = this[i].copy(startMs = s, endMs = e) }
    }

    /** Subtitle Edit's StartTimeKeepDuration: moves start to [startMs] while keeping duration unchanged. */
    fun setStartKeepDuration(list: List<SubEntry>, i: Int, startMs: Long): List<SubEntry> {
        val e = list.getOrNull(i) ?: return list
        val s = startMs.coerceAtLeast(0)
        val dur = (e.endMs - e.startMs).coerceAtLeast(0)
        return retime(list, i, s, s + dur)
    }

    /** Subtitle Edit's Duration setter: updates end time to keep [durationMs] (>= 100 ms) from start. */
    fun setDuration(list: List<SubEntry>, i: Int, durationMs: Long): List<SubEntry> {
        val e = list.getOrNull(i) ?: return list
        val dur = durationMs.coerceAtLeast(100)
        return retime(list, i, e.startMs, e.startMs + dur)
    }

    /**
     * Subtitle Edit's SetCueTimeHelper.SetStart («set start» at the video's place): the start
     * there and the end kept; at or past the end, the end moves along so the line keeps its duration
     * (or [minMs], Subtitle Edit's minimum display time, when it had none).
     */
    fun setStartAt(list: List<SubEntry>, i: Int, startMs: Long, minMs: Long = MIN_DISPLAY_MS): List<SubEntry> {
        val e = list.getOrNull(i) ?: return list
        val s = startMs.coerceAtLeast(0)
        if (s < e.endMs) return retime(list, i, s, e.endMs)
        val d = (e.endMs - e.startMs).takeIf { it > 0 } ?: minMs
        return retime(list, i, s, s + d)
    }

    /** SetCueTimeHelper.SetEnd: the end there and the start kept; at or before the start, the start moves back (not below 0). */
    fun setEndAt(list: List<SubEntry>, i: Int, endMs: Long, minMs: Long = MIN_DISPLAY_MS): List<SubEntry> {
        val e = list.getOrNull(i) ?: return list
        if (endMs > e.startMs) return retime(list, i, e.startMs, endMs)
        val d = (e.endMs - e.startMs).takeIf { it > 0 } ?: minMs
        return retime(list, i, (endMs - d).coerceAtLeast(0), endMs.coerceAtLeast(0))
    }

    /**
     * Subtitle Edit v5.5.0-rc6's WaveformSetStartAndOffsetTheRest: sets cue [i]'s start to [startMs]
     * and shifts cue [i] and all following cues by the exact same delta, preserving every cue's duration.
     */
    fun setStartAndOffsetRest(list: List<SubEntry>, i: Int, startMs: Long): List<SubEntry> {
        val e = list.getOrNull(i) ?: return list
        val target = startMs.coerceAtLeast(0)
        val delta = target - e.startMs
        if (delta == 0L) return list
        return list.mapIndexed { k, cue ->
            if (k < i) cue
            else {
                val dur = (cue.endMs - cue.startMs).coerceAtLeast(0)
                val ns = (cue.startMs + delta).coerceAtLeast(0)
                cue.copy(startMs = ns, endMs = ns + dur)
            }
        }
    }

    fun retext(list: List<SubEntry>, i: Int, text: String): List<SubEntry> =
        if (i in list.indices) list.toMutableList().apply { this[i] = this[i].copy(text = text) } else list

    private val TAG_RE = Regex("<[^>]+>|\\{\\\\[^}]*\\}")
    private val BIDI_CTRL = setOf('\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069')

    private fun stripForMetrics(text: String): String {
        val noTags = TAG_RE.replace(text, "")
        val sb = StringBuilder(noTags.length)
        for (c in noTags) if (c != '\r' && c !in BIDI_CTRL) sb.append(c)
        return sb.toString()
    }

    /** Per-line visible character lengths (tags & invisible bidi control marks excluded), matching Subtitle Edit. */
    fun lineLengths(text: String): List<Int> {
        val clean = stripForMetrics(text)
        if (clean.isEmpty()) return listOf(0)
        return clean.split('\n').map { it.trim().length }
    }

    /** Total visible characters excluding line breaks, tags, and invisible bidi marks. */
    fun visibleCharCount(text: String): Int = stripForMetrics(text).count { it != '\n' }

    /** Characters per second (matching Subtitle Edit's SubtitleTextInfoHelper.GetCharactersPerSecond). */
    fun cps(text: String, startMs: Long, endMs: Long): Double {
        val durMs = endMs - startMs
        if (durMs < 1) return 0.0
        val chars = visibleCharCount(text)
        return chars * 1000.0 / durMs
    }

    /** Subtitle Edit's UnbreakLine: joins multi-line text onto one clean line, preserving any RLE/PDF embedding. */
    fun unbreak(text: String): String {
        val embedded = text.any { it == Rtl.RLE || it == Rtl.PDF }
        val raw = if (embedded) text.filterNot { it == Rtl.RLE || it == Rtl.PDF } else text
        val joined = raw.replace("\r\n", "\n").split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .replace(Regex(" {2,}"), " ")
        return if (embedded && joined.isNotEmpty()) Rtl.embed(joined) else joined
    }

    /**
     * Subtitle Edit's AutoBreakLine: balances a cue cleanly across up to two lines respecting dialog
     * dashes, Arabic/Latin clause punctuation, and [maxLineLength], while preserving RLE/PDF marks.
     */
    fun autoBreak(text: String, maxLineLength: Int = MAX_LINE_LENGTH): String {
        val embedded = text.any { it == Rtl.RLE || it == Rtl.PDF }
        val raw = if (embedded) text.filterNot { it == Rtl.RLE || it == Rtl.PDF } else text
        val single = raw.replace("\r\n", "\n").split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .replace(Regex(" {2,}"), " ")
        if (single.isEmpty()) return ""

        // Dialog break: two speakers separated by a dash ("- ... - ..." or "... - ...")
        val dialogBreak = Regex("(?<=\\S)\\s+(?=[-–—]\\s*\\S)").find(single)
        val broken = if (dialogBreak != null && (single.startsWith("-") || single.startsWith("–") || single.startsWith("—"))) {
            single.substring(0, dialogBreak.range.first).trim() + "\n" + single.substring(dialogBreak.range.last + 1).trim()
        } else {
            val visibleLen = visibleCharCount(single)
            if (visibleLen <= maxLineLength && !raw.contains('\n')) {
                single
            } else {
                val spaces = single.indices.filter { single[it] == ' ' }
                if (spaces.isEmpty()) {
                    single
                } else {
                    val mid = single.length / 2.0
                    val punct = setOf('.', '?', '؟', '!', '،', ',', ';', '؛', ':')
                    // Prefer breaking right after punctuation near the center; otherwise minimize line imbalance.
                    val best = spaces.minByOrNull { idx ->
                        val before = single.substring(0, idx).trim()
                        val after = single.substring(idx + 1).trim()
                        val over = maxOf(0, visibleCharCount(before) - maxLineLength) +
                            maxOf(0, visibleCharCount(after) - maxLineLength)
                        val dist = kotlin.math.abs(idx - mid)
                        val punctBonus = if (idx > 0 && single[idx - 1] in punct) -6.0 else 0.0
                        over * 100.0 + dist + punctBonus
                    }
                    if (best == null) single
                    else single.substring(0, best).trim() + "\n" + single.substring(best + 1).trim()
                }
            }
        }
        return if (embedded && broken.isNotEmpty()) Rtl.embed(broken) else broken
    }

    /** What a cue may need a look at, against its picture. */
    enum class Flag(val label: String) {
        EMPTY("بلا نص"),
        NOT_ARABIC("بلا حروف عربية"),
        SHORT("أقصر من ثلث ثانية"),
        OVERLAP("يتداخل مع السابق"),
        LONG("أكثر من سطرين")
    }

    /**
     * 3.0.62: whether the subtitle is an Arabic one (or of another script of its kind): of its lines that have letters, one in ten at the
     * least. One in another language, as films have them inside, is not to be looked at again line by line for that alone.
     */
    fun arabic(list: List<SubEntry>): Boolean {
        var all = 0; var of = 0
        for (k in list.indices step maxOf(1, list.size / 400)) {
            val t = list[k].text
            if (t.count { Rtl.isRtlLetter(it) } >= 2) { all++; of++ } else if (t.count(Char::isLetter) >= 2) all++
        }
        return of * 10 >= all
    }

    fun flags(list: List<SubEntry>, i: Int, arabic: Boolean = true): Set<Flag> {
        val e = list[i]
        // (in the order they are written in, always)
        val f = java.util.EnumSet.noneOf(Flag::class.java)
        val text = e.text.trim()
        if (text.isEmpty() || Unread.isMark(text)) f.add(Flag.EMPTY)
        else if (arabic && text.count { Rtl.isRtlLetter(it) } < 2) f.add(Flag.NOT_ARABIC)
        if (e.endMs - e.startMs < 334) f.add(Flag.SHORT)
        // with the line before it at the same place (3.0.51: one at the top of the picture and one at its bottom show together)
        val place = Regions.placeOf(e.text)
        val before = (i - 1 downTo maxOf(0, i - 4)).firstOrNull { Regions.placeOf(list[it].text) == place }
        if (before != null && e.startMs < list[before].endMs) f.add(Flag.OVERLAP)
        if (text.lines().count { it.isNotBlank() } > 2) f.add(Flag.LONG)
        return f
    }

    /** The index among [spans] (start, end) that shares the most time with [startMs]..[endMs]; -1 if none does. */
    fun bestOverlap(startMs: Long, endMs: Long, spans: List<Pair<Long, Long>>): Int {
        var best = -1
        var bestLen = 0L
        // spans are sorted by start: look from the first that may overlap
        var lo = 0
        var hi = spans.size
        while (lo < hi) { val mid = (lo + hi) / 2; if (spans[mid].second <= startMs) lo = mid + 1 else hi = mid }
        var k = maxOf(0, lo - 1)
        while (k < spans.size && spans[k].first < maxOf(endMs, startMs + 1)) {
            val len = minOf(endMs, spans[k].second) - maxOf(startMs, spans[k].first)
            if (len > bestLen || (best < 0 && len >= 0 && spans[k].first == startMs)) { bestLen = maxOf(len, 0); best = k }
            k++
        }
        return best
    }
}
