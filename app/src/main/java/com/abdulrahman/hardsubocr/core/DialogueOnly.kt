package com.abdulrahman.hardsubocr.core

import java.util.concurrent.Future

/**
 * 3.0.61: of the pictures the engine gives of an area, those of the dialogue. One with a line of the subtitles' own look on it
 * ([LetterTrack.Line.own]) is, whatever a reader makes of it — but for one that stands at one side, beside all the others, in what is
 * plainly foreign letters: a sign of the scene. Other text comes on the area too, the more the higher it is: the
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
    /** Whether an Arabic text that is no line of the subtitles' own is one of the picture's texts, found and given by themselves ([ScreenTexts]). */
    private val elsewhere: (T, LetterTrack.Line) -> Boolean = { _, _ -> false },
    /** Has the app's reader look at a line's picture ([ScreenCheck.said]). */
    private val ask: (T, LetterTrack.Line) -> Future<ScreenCheck.Said?>
) {
    class Given<T>(val of: T, val line: LetterTrack.Line)
    private inner class Asked(val of: T, val line: LetterTrack.Line, val said: Future<ScreenCheck.Said?>)

    private var arabic = 0; private var tried = 0
    private val asked = ArrayDeque<Asked>(); private val wait = ArrayList<Given<T>>()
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
        while (asked.isNotEmpty() && (asked.size > MOST || asked.first().said.isDone)) told(asked.removeFirst(), out)
        return out
    }

    /** The film is over: what the reader had not told yet; and those that still wait, the dialogue being in another language, or none of it seen. */
    fun finish(): List<Given<T>> {
        val out = ArrayList<Given<T>>()
        while (asked.isNotEmpty()) told(asked.removeFirst(), out)
        out += wait; wait.clear()
        return out
    }

    private fun told(a: Asked, out: MutableList<Given<T>>) {
        val s = runCatching { a.said.get() }.getOrNull()
        if (s?.arabic == true) arabic++
        if (!a.line.own || a.line.aside) when {
            s != null && (s.strangers || !a.line.own && (if (a.line.placed) s.empty else s.none)) -> wait.add(Given(a.of, a.line))
            s?.arabic == true && !a.line.own && elsewhere(a.of, a.line) -> {}
            else -> out.add(Given(a.of, a.line))
        }
        if (arabic >= SEEN) { wait.forEach { left.add(longArrayOf(it.line.startUs, it.line.endUs)) }; wait.clear() }
    }

    private companion object {
        const val SEEN = 2      // so many pictures read as Arabic: the film's dialogue is
        const val TRIES = 12    // so many of its own lines are read for that
        const val MOST = 6      // so many pictures wait for the reader at a time
    }
}
