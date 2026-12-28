package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt

// ============================================================================ the open line among the cards (3.0.57)
//
// In the list the open line is a card of its own that stays where it is on the screen while the lines go through it: the next
// one's card goes in at its lower edge as the one before comes out at its upper edge, and all the others follow by as much. A line
// touched elsewhere opens out of its own card, and shuts back into it. Everything that moves in the list moves with one clock, and
// the first frame of each way is the last one that was there.

/** One line that is open, or on its way there or back. */
@Stable
internal class OpenLine(val key: String, id: Long, open: Boolean, private val gate: LineGate) {
    var id by mutableLongStateOf(id)
    /** 0 as its card lies in the list, 1 open. Read as it is laid out and drawn. */
    var o by mutableFloatStateOf(if (open) 1f else 0f)
        internal set
    internal var from = 0f
    internal var to = 1f
    /** On its way between the two: what its card says is there too. */
    var faced by mutableStateOf(!open)
        internal set
    /** Somebody writes in it. */
    var written = false
    /** All its parts are there: before that it does not begin to open. */
    internal var ready = open
    // told by its parts as they are laid out (px)
    internal var picture = 0
    internal var words = 0
    internal var head = 0
    /** How high it was laid out last, shut and open. */
    internal var shut = 0
    internal var whole = 0
    /** How much of its head is laid out now. */
    internal var headNow = 0
    internal var missing = 0
    internal var rest: Int
        get() = gate.rest
        set(v) { gate.rest = v }

    /** Between two points of the screen where it lies: see [LineGate.off]. */
    internal fun off(): Float = gate.off(this)
    /** The same of its upper edge. */
    internal fun top(): Float = gate.top(this)
    internal fun high(exact: Float, laid: Int) = gate.high(this, exact, laid)

    // 3.0.59: its words, as its card has them and as its field has them. Broken into the same lines they are one and the same: they go from
    // the one place to the other, and nothing of them is seen twice
    internal var card: TextLayoutResult? = null
    internal var cardAt: LayoutCoordinates? = null
    internal var own: TextLayoutResult? = null
    internal var ownAt: LayoutCoordinates? = null
    private var asked: Pair<TextLayoutResult, TextLayoutResult>? = null
    private var alike = false
    /** The words are the same in both, line by line. */
    fun glides(): Boolean {
        val a = card ?: return false
        val b = own ?: return false
        if (asked?.first !== a || asked?.second !== b) {
            asked = a to b
            alike = a.lineCount == b.lineCount && !a.hasVisualOverflow && a.layoutInput.style.fontSize == b.layoutInput.style.fontSize &&
                (0 until a.lineCount).all { k -> abs((a.getLineRight(k) - a.getLineLeft(k)) - (b.getLineRight(k) - b.getLineLeft(k))) < 1.5f }
        }
        return alike
    }
    /** From where the field has them to where they are now, right edge on right edge. */
    fun way(): Offset {
        val o = o
        val a = cardAt; val b = ownAt
        if (o >= 1f || a == null || b == null || !a.isAttached || !b.isAttached) return Offset.Zero
        val p = b.localPositionOf(a, Offset.Zero)
        // (they are there before the parts under the field are clear)
        return Offset(p.x + a.size.width - b.size.width, p.y) * (1f - smoothstep(0f, 0.66f, o))
    }
}

@Stable
internal class LineGate(private val list: LazyListState) {
    /** What the list holds: the lines, the open one in its line's place; while lines go through it, its own card beside it. */
    class Places(val at: Int, val card: Int, val open: OpenLine?, private val shuts: List<OpenLine>) {
        fun size(lines: Int) = lines + if (at >= 0 && card != 0) 1 else 0
        /** The place in the list of the [pos]th line shown. */
        fun index(pos: Int) = when { at < 0 || card == 0 || pos < at -> pos; pos == at -> if (card < 0) at + 1 else at; else -> pos + 1 }
        fun pos(index: Int) = when { at < 0 || card == 0 || index <= at -> index; else -> index - 1 }
        fun isCard(index: Int) = at >= 0 && (card > 0 && index == at + 1 || card < 0 && index == at)
        fun line(id: Long): OpenLine? = open?.takeIf { it.id == id } ?: shuts.firstOrNull { it.id == id }
    }

    private class Pass(var from: Float, var to: Float, val below: Boolean)

    private var shown by mutableStateOf(Places(-1, 0, null, emptyList()))
    /** The same for what is asked as things are laid out: a change of it is told by the list, which is composed anew. */
    private var laid = shown
    var places: Places
        get() = shown
        private set(p) { laid = p; shown = p }
    /** How many ways there have been: one more, and [run] is to go on it. */
    var count by mutableIntStateOf(0)
        private set
    /** The clock of all that moves: 0 as something changes, 1 when everything is in its place. */
    private var v by mutableFloatStateOf(1f)
    private var now: OpenLine? = null
    private val shuts = ArrayList<OpenLine>()
    private val passes = HashMap<Long, Pass>()
    private var begun = false
    private var serial = 0
    private var had = 0
    internal var rest = 0
    // where on the screen the open line (or the one that shuts) is, and where it goes
    private var held = -1
    private var y0 = 0
    private var y1 = 0
    private var asks = false
    /** The writing in a line that has been left: to be let go. */
    var letGo = false

    /** The list has just been made: what is open is open. */
    fun fresh() { begun = false; now = null; shuts.clear(); passes.clear(); edges.clear(); seenAt.clear(); part = 0f; over = false; v = 1f; asks = false; places = Places(-1, 0, null, emptyList()) }

    /**
     * Line [id], the [pos]th of the [lines] shown, is the open one (null: none); [where] says where a line is, [of] which is there.
     * Told as it is composed.
     */
    fun to(id: Long?, pos: Int, lines: Int, where: (Long) -> Int, of: (Int) -> Long?) {
        val was = now
        val more = lines - had
        // (what was over is over: its cards are whole)
        if (over && id != was?.id) { over = false; passes.clear() }
        had = lines
        if (!begun) {
            begun = true
            now = id?.let { OpenLine("open${++serial}", it, true, this) }
            places = Places(if (id == null) -1 else pos, 0, now, emptyList())
            return
        }
        if (id == was?.id) {
            if (id != null && pos != places.at) places = Places(pos, places.card, now, shuts.toList())
            return
        }
        val info = Snapshot.withoutReadObservation { list.layoutInfo }
        val seen = info.visibleItemsInfo
        val lay = was?.let { w -> seen.firstOrNull { it.key == w.key } }
        val old = was?.let { where(it.id) } ?: -1
        // what moves goes on from where it is
        for (q in passes.values) q.from = lerpF(q.from, q.to, v)
        was?.let { it.from = it.o }
        for (s in shuts) s.from = s.o
        var card = 0
        if (id != null && was != null && lay != null && (if (old >= 0) abs(pos - old) == 1 else abs(pos - places.at) <= 1)) {
            // the lines go through it. One that is deleted leaves its place to the next; two made one take the next one's card in;
            // of one made two, the second comes out under it; and a new line has no card yet that would go in
            val way = if (if (old >= 0) pos > old else pos >= places.at) 1 else -1
            val known = seen.any { it.key == id }
            shuts.removeAll { it.id == id }
            if (old < 0 && pos == places.at && more > 0) of(pos + 1)?.let { passes[it] = Pass(0f, 1f, true) }
            else if (known || old < 0 && more < 0) { passes[id] = Pass(passes[id]?.from ?: 1f, 0f, way > 0); card = way }
            if (old >= 0) passes[was.id] = Pass(passes[was.id]?.from ?: 0f, 1f, way < 0)
            was.id = id
            held = pos; y0 = lay.offset; y1 = y0.coerceAtLeast(0)
        } else {
            if (was != null) {
                passes.remove(was.id)
                if (old >= 0 && lay != null) { was.to = 0f; was.faced = true; shuts.add(was) }
                if (was.written) letGo = true
            }
            if (id != null) {
                // it opens out of its card (one that was shutting opens again)
                passes.remove(id)
                val again = shuts.firstOrNull { it.id == id }?.also { shuts.remove(it) }
                val tile = seen.firstOrNull { it.key == (again?.key ?: id) }
                val next = again ?: OpenLine("open${++serial}", id, false, this)
                next.from = next.o; next.to = 1f; next.faced = true
                now = next
                held = pos
                y0 = tile?.offset ?: if (pos > places.pos(seen.lastOrNull()?.index ?: 0)) info.viewportEndOffset else info.viewportStartOffset - 200
                y1 = 0
            } else {
                now = null
                held = if (lay != null) old else -1
                y0 = lay?.offset ?: 0; y1 = y0.coerceAtLeast(0)
                // (near the list's end it comes to lie lower, as what is under it would not reach the screen's foot: it goes there at once,
                // rather than up a little with its own head and then down with the list)
                val last = seen.lastOrNull()
                if (lay != null && last != null && was!!.shut > 0 && last.index == info.totalItemsCount - 1) {
                    val under = last.offset + last.size - lay.offset - lay.size
                    y1 = maxOf(y1, info.viewportEndOffset - info.afterContentPadding - under - was.shut)
                    seen.firstOrNull()?.takeIf { it.index == 0 }?.let { y1 = minOf(y1, maxOf(y0, lay.offset - it.offset)) }
                }
            }
        }
        places = Places(if (id == null) -1 else pos, card, now, shuts.toList())
        asks = held >= 0
        v = 0f
        count++
    }

    // ---------------------------------------------------------------- whole points
    //
    // Things are laid out on whole points of the screen, and here several of them move at once, some up and some down: each brought to
    // its nearest point by itself, what lies on two of them trembled by a point to and fro. So a height is what is left between two
    // edges, each at the nearest point to where it is: what goes one way goes only that way.

    /** How far where the held line really is lies from the point it is laid out at. */
    private var part = 0f
    /** The same of the farther edge of each line that grows or shrinks, by its place in the list: as it was laid out last. */
    private val edges = HashMap<Int, Float>()
    private fun placeOf(line: OpenLine?, card: Long): Int {
        val p = laid
        if (line != null && line === p.open) return p.index(p.at)
        return seenAt[line?.id ?: card] ?: -1
    }
    private val seenAt = HashMap<Long, Int>()
    /** Told as the list is composed: the place of a line in it. */
    internal fun seen(id: Long, at: Int) { seenAt[id] = at }
    private fun near(at: Int): Float {
        if (at < 0 || v >= 1f || held < 0) return 0f
        val h = laid.index(held)
        if (at == h) return part
        val beside = if (at > h) edges.keys.filter { it in h until at }.maxOrNull() else edges.keys.filter { it in at + 1 until h }.minOrNull()
        return if (beside == null) part else edges.getValue(beside)
    }
    /** What is told to a height so that its lower edge comes to the nearest point (of a line over the held one: its upper edge). */
    internal fun off(line: OpenLine): Float = near(placeOf(line, 0L)).let { if (above(placeOf(line, 0L))) -it else it }
    internal fun top(line: OpenLine): Float {
        val at = placeOf(line, 0L)
        val e = near(at)
        // (over the held one it is its lower edge that is known: how high it is, from how high it was open)
        return if (!above(at) || line.whole <= 0) e else lerpF(line.shut.toFloat(), line.whole.toFloat(), line.o).let { exact -> e - exact + (exact - e).roundToInt() }
    }
    private fun above(at: Int) = held >= 0 && at in 0 until laid.index(held)
    /** A line's height as it really is, and as it was laid out. */
    internal fun high(line: OpenLine?, exact: Float, laid: Int, card: Long = 0L) {
        val at = placeOf(line, card)
        if (at < 0) return
        val e = near(at)
        edges[at] = if (above(at)) e - exact + laid else e + exact - laid
    }

    /** Before the frame of a change is laid out: what is held stays where it is on the screen. */
    fun pins() {
        if (!asks) return
        asks = false
        list.requestScrollToItem(places.index(held).coerceAtLeast(0), -y0)
    }

    /** All that moves goes to its place: with every frame, before it is laid out, and the held line's upper edge where it is to be. */
    suspend fun run() {
        if (v >= 1f) return
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val way = TargetBasedAnimation(spring(1f, TURN_STIFF, 0.0008f), Float.VectorConverter, 0f, 1f)
        // (the frame that is on the screen is the first one: this one is the next)
        var begin = Long.MIN_VALUE
        var waits = 0
        var follows = held >= 0
        do {
            val done = withFrameNanos { t ->
                // (until all of the line's parts are there, and it is known how high it will be, nothing moves: all under it would jump as they come)
                if (begin == Long.MIN_VALUE && now?.ready == false && waits++ < 10) return@withFrameNanos false
                if (begin == Long.MIN_VALUE) begin = t - 8_000_000L
                val at = if (scale <= 0f) Long.MAX_VALUE else ((t - begin) / scale).toLong()
                val end = scale <= 0f || way.isFinishedFromNanos(at)
                v = if (end) 1f else way.getValueFromNanos(at).coerceIn(0f, 1f)
                now?.let { it.o = lerpF(it.from, it.to, v) }
                for (s in shuts) s.o = lerpF(s.from, s.to, v)
                // (a finger that moves the list takes it from here)
                if (list.isScrollInProgress) follows = false
                if (follows) {
                    val y = lerpF(y0.toFloat(), y1.toFloat(), v)
                    part = y - y.roundToInt()
                    list.requestScrollToItem(places.index(held).coerceAtLeast(0), -y.roundToInt())
                } else part = 0f
                edges.clear()
                end
            }
        } while (!done)
        shuts.clear(); edges.clear(); part = 0f
        now?.faced = false
        places = Places(places.at, 0, now, emptyList())
        held = -1
        over = true
    }
    /** Everything is in its place, but the card that has gone in is in the list still: until it is not, it stays gone. */
    private var over = false
    /** The list has been composed with the lines as they are at last. */
    fun settled() { if (over) { over = false; passes.clear(); seenAt.clear() } }

    /** How much of a line's card is out of the open one, and at which side of it. */
    internal fun out(id: Long): Float { count; val q = passes[id]; return if (q == null) { v; 1f } else lerpF(q.from, q.to, v).coerceIn(0f, 1f) }
    internal fun below(id: Long): Boolean = passes[id]?.below == true
    /** A card that goes in or comes out, on whole points. */
    internal fun cardHigh(id: Long, exact: Float): Int {
        val at = seenAt[id] ?: return exact.roundToInt()
        val e = near(at)
        val h = (exact + if (above(at)) -e else e).roundToInt().coerceAtLeast(0)
        high(null, exact, h, id)
        return h
    }
}

/** A line's card in the list: as much of it as is out of the open one, which it goes into or comes out of. */
internal fun Modifier.outOf(gate: LineGate, id: Long): Modifier = this.clipToBounds().layout { m, c ->
    val p = m.measure(c)
    val out = gate.out(id)
    val h = if (out >= 1f) p.height else gate.cardHigh(id, p.height * out)
    layout(p.width, h) { if (h > 0) p.place(0, if (gate.below(id)) h - p.height else 0) }
}

/** The open line's card, as high as it is open: from what its card shows in the list to all of it. */
internal fun Modifier.asOpen(line: OpenLine): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    val o = line.o
    val h = if (o >= 1f) p.height + line.missing else {
        // (its head is laid out in part: all of it is what it will be)
        val all = p.height - line.headNow + line.head + line.missing
        line.shut = line.picture + line.words + 20.dp.roundToPx(); line.whole = all
        val exact = lerpF(line.shut.toFloat(), all.toFloat(), o)
        (exact + line.off()).roundToInt().coerceAtLeast(0).also { line.high(exact, it) }
    }
    layout(p.width, h.coerceAtLeast(0)) { p.place(0, 0) }
}

/** The room between the parts of an open line. */
internal val LINE_GAP = 6.dp

/** What is over the open line comes in from above it, and makes its room as it does. */
internal fun Modifier.headOf(line: OpenLine?): Modifier = if (line == null) this.padding(bottom = LINE_GAP) else this.layout { m, c ->
    val p = m.measure(c)
    val all = p.height + LINE_GAP.roundToPx()
    line.head = all
    val o = line.o
    // (what is under it stands at the nearest point to where it is, whatever the point the card's own edge is at)
    val h = if (o >= 1f) all else (all * o + line.top()).roundToInt().coerceIn(0, all)
    line.headNow = h
    layout(p.width, h) { if (o >= 1f) p.place(0, 0) else p.placeWithLayer(0, h - all) { alpha = line.clear } }
}

/** What the card says under its picture, over the open line's own parts and without a room of its own: clear while it is shut. */
internal fun Modifier.faceOf(line: OpenLine): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    val lead = if (line.picture > 0) 8.dp.roundToPx() else 0
    // (its layer goes on under its last line: the points of a last ي are there)
    line.words = p.height - INK.roundToPx() + lead
    layout(p.width, 0) { p.placeWithLayer(0, lead) { alpha = (1f - line.o * 3.4f).coerceIn(0f, 1f) } }
}.padding(bottom = INK)

/** How clear the open line's own parts are: they come together, as what its card said is gone. */
internal val OpenLine.clear: Float get() = ((o - 0.28f) / 0.5f).coerceIn(0f, 1f)
/** The open line's own parts, as clear as it is open. */
internal fun Modifier.bodyOf(line: OpenLine?): Modifier = if (line == null) this else this.graphicsLayer { alpha = line.clear }

/** The parts that are made a frame each after the text: until they are there, the card knows from the line before how high they are. */
internal fun Modifier.restOf(line: OpenLine?, made: () -> Boolean): Modifier = if (line == null) this else this.layout { m, c ->
    val p = m.measure(c)
    if (made()) { line.rest = p.height; line.missing = 0; line.ready = true } else line.missing = (line.rest - p.height).coerceAtLeast(0)
    layout(p.width, p.height) { p.place(0, 0) }
}
