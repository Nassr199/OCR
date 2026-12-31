package com.abdulrahman.hardsubocr.core

import java.util.concurrent.Future

/**
 * 3.0.61: of the pictures the engine gives of an area, those of the dialogue. One with a line of the subtitles' own look on it
 * ([LetterTrack.Line.own]) is, whatever a reader makes of it — but for one that stands at one side, beside all the others, in which
 * it sees no Arabic word: a sign of the scene. Other text comes on the area too, the more the higher it is: the
 * names of a film's credits, a site's name, and at times a shape of the scene that passes for letters. Where the dialogue is
 * seen to be Arabic, what the app's reader sees to be in foreign letters, or to be no letters at all, is left out — where a line of
 * the subtitles would stand ([LetterTrack.Line.placed]) only when it sees none: a short word may be hard to make out. Where it sees
 * Arabic ones, sure of them or not, the picture stays: a line in another hand, a sign's translation — unless the texts of the
 * picture are looked for as well: it is one of those. Until two of the film's pictures were read as Arabic, those that would be
 * left out wait; if that never comes, they are given after all.
 *
 * The reader takes its time, on threads of its own; the lines of the dialogue wait for nothing.
 */
class DialogueOnly<T>(
    /** How wide the pictures are, so that those that wait take little room ([Packed]); 0: they are kept as they are. */
    private val wide: (T) -> Int = { 0 },
    /** Whether an Arabic text that is no line of the subtitles' own is one of the picture's texts, found and given by themselves ([ScreenTexts]). */
    private val elsewhere: (T, LetterTrack.Line) -> Boolean = { _, _ -> false },
    /** Has the app's reader look at a line's picture ([ScreenCheck.said]). */
    private val ask: (T, LetterTrack.Line) -> Future<ScreenCheck.Said?>
) {
    class Given<T>(val of: T, val line: LetterTrack.Line)
    private inner class Asked(val of: T, val line: LetterTrack.Line, val said: Future<ScreenCheck.Said?>)

    /** One that waits for the film's language to be known, its pictures put away. */
    private inner class Kept(val of: T, line: LetterTrack.Line) {
        private val w = wide(of)
        private val argb = if (w > 0) Packed.of(line.argb, w) else null; private val blend = if (argb != null) line.blend?.let { Packed.of(it, w) } else null
        private val line = if (argb == null) line else line.with(IntArray(0), if (blend == null) line.blend else null, line.came)
        val startUs = line.startUs; val endUs = line.endUs
        fun given() = Given(of, if (argb == null) line else line.with(argb.open(), blend?.open() ?: line.blend, line.came))
    }

    private var arabic = 0; private var tried = 0
    private val asked = ArrayDeque<Asked>(); private val wait = ArrayDeque<Kept>()
    /** What was left out: from when to when. */
    val left = ArrayList<LongArray>()
    /** How many pictures were read. */
    var reads = 0; private set

    /** The pictures known to be the dialogue's once [l] is in. */
    fun push(of: T, l: LetterTrack.Line): List<Given<T>> {
        val out = ArrayList<Given<T>>()
        val sure = l.own && !l.aside; val tells = l.own && arabic < SEEN && tried < TRIES
        if (tells) tried++
        if (!sure || tells) { reads++; asked.addLast(Asked(of, l, ask(of, l))) }
        if (sure) out.add(Given(of, l))
        // (large pictures wait two at a time: they take room)
        while (asked.isNotEmpty() && (asked.size > (if (l.argb.size > LARGE) 2 else MOST) || asked.first().said.isDone)) told(asked.removeFirst(), out)
        return out
    }

    /** The film is over: what the reader had not told yet; and those that still wait, the dialogue being in another language, or none of it seen. */
    fun finish(): List<Given<T>> {
        val out = ArrayList<Given<T>>()
        while (asked.isNotEmpty()) told(asked.removeFirst(), out)
        while (wait.isNotEmpty()) out += wait.removeFirst().given()
        return out
    }

    private fun told(a: Asked, out: MutableList<Given<T>>) {
        val s = runCatching { a.said.get() }.getOrNull()
        if (s?.arabic == true) arabic++
        if (!a.line.own || a.line.aside) when {
            s != null && (s.strangers || (if (a.line.own || a.line.placed) s.empty else s.none)) -> { wait.add(Kept(a.of, a.line)); if (wait.size > WAIT) out.add(wait.removeFirst().given()) }
            s?.arabic == true && !a.line.own && elsewhere(a.of, a.line) -> {}
            else -> out.add(Given(a.of, a.line))
        }
        if (arabic >= SEEN) { wait.forEach { left.add(longArrayOf(it.startUs, it.endUs)) }; wait.clear() }
    }

    private companion object {
        const val SEEN = 2      // so many pictures read as Arabic: the film's dialogue is
        const val TRIES = 12    // so many of its own lines are read for that
        const val MOST = 6      // so many pictures wait for the reader at a time
        const val LARGE = 600_000 // ...fewer of more pixels than this
        const val WAIT = 24     // so many wait for the language, at most: the first of them is given after all when another comes
    }
}
