package com.abdulrahman.hardsubocr.core

/**
 * 3.0.64: which frame of the film the picture that has just come to the view is. mpv tells a frame's place as it takes the frame up ([told]), and
 * shows it later: some 50 ms at most, so a whole frame or two. What follows the film at that word, the subtitle over it above all, came before the
 * picture it belongs to: 34 ms on a phone, in a film of 24 frames a second. The view says when a new picture is there to be drawn ([came]), and the
 * place goes on then: what is over the film is drawn in the very turn of the screen the picture is.
 *
 * mpv shows the frames in the order it took them up, and says how many it has left out ([leftOut]): those told and not left out are those shown, one
 * for one, however late a busy phone shows them. But a picture the view has not taken yet is replaced by the next, and nothing says so: the phone
 * was busy for longer than a frame lasts, and each time the count would be one behind for good. So the frames' own times hold it: a film's frames
 * are due one after the other on the phone's clock as they lie in the film ([line]), and none is shown before it is due.
 *
 * No place to go to: NaN.
 */
class FramesShown {
    /** A frame mpv has told of: its place; when it was told; and its place on the clock the film is played by, ns from the film's beginning. */
    private class Told(val place: Double, val at: Long, val due: Double)

    private val waits = ArrayDeque<Told>()
    private var last: Told? = null
    /** How long a frame lasts, ns. */
    private var gap = 0.0
    /** What lies between the film's clock and the phone's: the latest pictures came then, or a little after. */
    private var line = Double.NaN
    /** So many pictures have come since the film went on. */
    private var since = 0

    /** The view has taken the picture that came last, then; or has not yet. */
    private var taken = true
    private var takenAt = 0L
    /** How many mpv has left out so far, by its own count; and how many of them are still among those that wait. */
    private var out = 0L
    private var owed = 0
    /** One was gone by at a word, then: its picture may come a moment after that word. */
    private var overtook = 0L
    /** So many pictures, one after the other, that came too long after their word, and too soon after it. */
    private var old = 0
    private var young = 0
    private var unseen = 0
    /** No picture comes: there is no view, or it is not seen. The places are gone by alone then. */
    private var blind = true

    /** The film stands, or goes on from another place. */
    fun breaks() { waits.clear(); last = null; gap = 0.0; line = Double.NaN; since = 0; taken = true; takenAt = 0; owed = 0; overtook = 0; old = 0; young = 0; unseen = 0 }
    /** The view has gone. */
    fun gone() { breaks(); blind = true }

    /** mpv has taken up the frame at [place], at [now] of the phone's clock (ns), of a film [speed] times as fast. The place the film is at, if no picture tells it. */
    fun told(place: Double, now: Long, speed: Double): Double {
        val t = Told(place, now, place / (if (speed > 0.0) speed else 1.0) * 1e9)
        last?.let { val g = t.due - it.due; if (g > 0 && g < 600e6) gap = g }
        last = t; waits.addLast(t)
        if (blind) { while (waits.size > HOLDS + 1) waits.removeFirst(); return place }
        pays()
        // mpv holds no more than two: the one it draws and the one after. What was told before those has been shown, whether or not anything said so
        var at = Double.NaN
        while (waits.size > HOLDS) { at = waits.removeFirst().place; overtook = now; if (owed > 0) owed--; unseen++ }
        if (unseen > UNSEEN) { breaks(); last = t; blind = true; return place }
        return at
    }

    /** mpv's own count of the frames it did not show ([count]); it begins anew with every place it goes to. */
    fun leftOut(count: Long) {
        val more = if (count >= out) count - out else count
        out = count
        if (!blind && more > 0) { owed = (owed + more).coerceAtMost(UNSEEN.toLong()).toInt(); pays() }
    }
    /** (the newest one is not among them: it was taken up after) */
    private fun pays() { while (owed > 0 && waits.size > 1) { waits.removeFirst(); owed-- } }

    /** A new picture is there, at [now]: the place of its frame. */
    fun came(now: Long): Double {
        unseen = 0
        // one told less than this before is not the picture's: a frame is shown 50 ms after its word, or one frame after it, or two of a fast film
        val sure = if (gap >= 25e6) 25e6 else gap * 1.5
        if (blind) { blind = false; while (waits.size > 1 && gap > 0 && now - waits[1].at >= sure) waits.removeFirst() }
        if (waits.isEmpty()) { taken = false; return Double.NaN }
        // (the word of the next but one came a moment before this picture of the one before)
        if (overtook > 0 && now - overtook < MOMENT && (line.isNaN() || now < line + waits[0].due - gap * 0.3)) { overtook = 0; taken = false; return Double.NaN }
        if (gap > 0) {
            // the next of them, where the first may have been replaced before the view took it, and the next is due
            val until = if (taken) takenAt + TAKES else now.toDouble()
            while (waits.size > 1 && !line.isNaN() && line + waits[0].due <= until && now - waits[1].at >= sure && now >= line + waits[1].due - gap * 0.3) waits.removeFirst()
            val age = now - waits[0].at
            old = if (waits.size > 1 && age > longest()) old + 1 else 0
            young = if (age < sure) young + 1 else 0
            if (old >= ROW) { old = 0; line = Double.NaN; waits.removeFirst() }
            else if (young >= ROW) { young = 0; line = Double.NaN; taken = false; return Double.NaN }
        }
        taken = false
        val t = waits.removeFirst(); val r = now - t.due
        // none comes before its time: the line is the soonest's. After a place the film's clock turns to the sound, by some 8 ms a frame at most
        line = if (line.isNaN() || r < line) r else line + minOf(r - line, if (since < TURNS) 8e6 else 2e6)
        since++
        return t.place
    }
    /** So long after its word, at most, a frame is shown where the phone keeps up; halfway from there to where the one after it would be. */
    private fun longest(): Double = if (gap < 25e6) gap * 2.5 else maxOf(53e6, (minOf(gap, 50e6) + 50e6 + gap) / 2)

    /** The view has taken the picture that is there, at [now]: another one comes with a word of its own. */
    fun drawn(now: Long) { if (!taken) { taken = true; takenAt = now } }

    /** No word and no picture for a while: the place the film is at. (What still waits is counted on: its pictures may be on their way.) */
    fun rest(): Double = waits.lastOrNull()?.place ?: Double.NaN

    companion object {
        private const val HOLDS = 2
        /** Nobody sees the film where so many frames have gone by without a picture. */
        private const val UNSEEN = 8
        /** The view draws in another thread: it takes a picture so long after it was asked to, at most. */
        private const val TAKES = 12e6
        private const val MOMENT = 4_000_000L
        private const val TURNS = 36
        private const val ROW = 3
    }
}
