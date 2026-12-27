package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

// ============================================================================ from one line to another (3.0.57)
//
// The open line is one place that stays where it is, and the lines go through it as a film goes through its gate: the next one's
// picture follows this one's, its text comes from below as this one's leaves upward (the other way for the line before), and of
// the number and the times only the figures that differ turn over. Nothing goes dark, nothing is made anew, and the keyboard stays.
// (The place was dimmed and lit again at each line, and its picture was asked for only then; in the list, one card closed as
// another opened while the list ran after it.)

/** The one motion of all that: quick, and at rest without a swing. */
internal const val TURN_STIFF = 420f

/**
 * A strip of frames going through a gate, a frame for each thing shown there. Told to go on while it still moves, it goes on from
 * where it is at the speed it has: a finger held on the arrow makes one movement of many lines.
 */
@Stable
internal class Strip {
    /** The frame in the gate, or on its way there: one more for what comes after, one less for what was before. */
    var frame by mutableIntStateOf(0)
        private set
    private val at = Animatable(0f, 0.0015f)
    /** Where the strip is: at [frame] when it is still. Read as things are laid out and drawn. */
    val place: Float get() = at.value
    /** How far the frame [k] is from the gate: 0 in it, 1 a whole frame below, -1 above. */
    fun off(k: Int) = k - at.value
    fun step(way: Int) { frame += way }
    suspend fun goes() { at.animateTo(frame.toFloat(), spring(1f, TURN_STIFF, 0.0015f)) }
}

/** Which line is open, and the [strip] of the lines that have been. */
@Stable
internal class LineTurn {
    val strip = Strip()
    private var line = Long.MIN_VALUE
    private var index = 0
    /** Which way the last step went: 1 on, -1 back. */
    var way = 1
        private set

    /** Line [id], the [at]th, is the open one: told as it is composed, so that its first frame is the first of its way in. */
    fun to(id: Long, at: Int) {
        if (id != line && line != Long.MIN_VALUE) { way = if (at >= index) 1 else -1; strip.step(way) }
        line = id; index = at
    }
}

@Composable
internal fun rememberLineTurn(id: Long, at: Int): LineTurn {
    val turn = remember { LineTurn() }
    remember(id, at) { turn.to(id, at); 0 }
    LaunchedEffect(turn.strip.frame) { turn.strip.goes() }
    return turn
}

/**
 * As high as the frame in the gate, and between two of them as high as the way it has come: [others] knows how high the frames that
 * have left were. What changes in place (a line written longer) is eased by itself.
 */
internal fun Modifier.stripHeight(strip: Strip, others: (Int) -> Int?): Modifier = this.then(StripHeight(strip, others))

private data class StripHeight(val strip: Strip, val others: (Int) -> Int?) : ModifierNodeElement<StripHeightNode>() {
    override fun create() = StripHeightNode(strip, others)
    override fun update(node: StripHeightNode) { node.strip = strip; node.others = others }
}

private class StripHeightNode(var strip: Strip, var others: (Int) -> Int?) : Modifier.Node(), LayoutModifierNode {
    private var frame = Int.MIN_VALUE
    private var high = 0
    /** Eases the height of what is in the gate; not asked while [fresh]: another thing has just come there, as high as it is. */
    private val eased = Animatable(0f, 0.5f)
    private var fresh = true

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        if (strip.frame != frame) {
            frame = strip.frame; high = p.height; fresh = true
            coroutineScope.launch { eased.snapTo(high.toFloat()); fresh = false }
        } else if (p.height != high) {
            high = p.height
            if (fresh) coroutineScope.launch { eased.snapTo(high.toFloat()); fresh = false }
            else coroutineScope.launch { eased.animateTo(high.toFloat(), spring(1f, 700f, 0.5f)) }
        }
        val eases = eased.value
        val now = if (fresh) p.height.toFloat() else eases
        fun of(k: Int) = if (k == frame) now else others(k)?.toFloat() ?: now
        val at = strip.place
        val a = floor(at).toInt()
        val h = lerpF(of(a), of(a + 1), at - a).roundToInt().coerceAtLeast(0)
        // still, its top stays as it grows; on the way, the middle of the one is over the middle of the other
        val still = at == frame.toFloat()
        return layout(p.width, h) { p.place(0, if (still) 0 else (h - p.height) / 2) }
    }
}

/** How far a line's text goes as it leaves and as it comes. */
internal val TURN = 20.dp

/** How clear a text is that is [off] a frame's way from its place: the one that leaves is gone before the next one is clear. */
internal fun leaves(off: Float) = (1f - abs(off) * 2.1f).coerceIn(0f, 1f)
internal fun comes(off: Float) = ((0.9f - abs(off)) / 0.7f).coerceIn(0f, 1f)

/** The texts that have left a place, as they were laid out: drawn as long as they are on their way out. */
@Stable
internal class Gone {
    private val texts = HashMap<Int, TextLayoutResult>()
    var laid: TextLayoutResult? = null
    private var frame = 0
    /** Counts the lines that have left, for whoever draws them: at rest nothing here was read, and nothing would have it drawn anew. */
    private var left by mutableIntStateOf(0)
    /** Told the frame that is in the gate now, before it is laid out. */
    fun at(now: Int) {
        if (now == frame) return
        laid?.let { texts[frame] = it }
        frame = now
        texts.keys.removeAll { it == now || abs(it - now) > 3 }
        left++
    }
    fun high(k: Int): Int? = texts[k]?.size?.height
    /** Behind what is in the gate, middle over middle, against the side the page is read from. */
    fun draw(scope: DrawScope, strip: Strip, color: Color, way: Dp = TURN) = with(scope) {
        if (left > 0) for ((k, t) in texts) {
            val off = strip.off(k)
            val a = leaves(off)
            if (a > 0.004f) drawText(t, color, Offset(side(t), (size.height - t.size.height) / 2f + off * way.toPx()), alpha = a)
        }
    }
}
private fun DrawScope.side(t: TextLayoutResult) = if (layoutDirection == LayoutDirection.Rtl) size.width - t.size.width else 0f

/** A line of small writing about the open line, that goes over to the next one's with the [turn]; written longer than its place, it ends in dots. */
@Composable
internal fun TurnText(text: AnnotatedString, turn: LineTurn, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(2)
    val strip = turn.strip
    val frame = strip.frame
    val gone = remember { Gone() }
    remember(frame) { gone.at(frame); 0 }
    val plain = style.copy(color = Color.Unspecified)
    Layout(
        content = {},
        modifier = modifier
            .semantics { this.text = text }
            .drawBehind {
                val way = 11.dp
                gone.draw(this, strip, color, way)
                val t = gone.laid ?: return@drawBehind
                val off = strip.off(frame)
                drawText(t, color, Offset(side(t), off * way.toPx()), alpha = if (off == 0f) 1f else comes(off))
            }
    ) { _, c ->
        val t = measurer.measure(text, plain, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = c.maxWidth))
        gone.laid = t
        layout(if (c.hasBoundedWidth) c.maxWidth else t.size.width, t.size.height) {}
    }
}

/**
 * The open line's picture on its film: the next one's follows it, edge to edge, as the lines go. A picture is there before it is
 * asked for ([ReadAhead]); one that is not yet read lets the one there is stay, and read slowly, its place is empty until it comes.
 */
@Composable
internal fun LinePicture(pic: EditorPic?, turn: LineTurn, widthPx: Int, modifier: Modifier = Modifier, none: String? = null, onHigh: (Int) -> Unit = {}) {
    val context = LocalContext.current
    val uri = pic?.uri
    val film = remember { Film(uri, uri?.let { PictureLoader.cached(it, widthPx) }) }
    remember(uri, widthPx) { film.wants(uri, uri?.let { PictureLoader.cached(it, widthPx) }, turn.way); 0 }
    LaunchedEffect(uri, widthPx) {
        if (uri == null || film.has(uri)) return@LaunchedEffect
        coroutineScope {
            val late = launch { delay(320); film.empty(uri, turn.way) }
            val read = PictureLoader.load(context, uri, widthPx)
            late.cancel()
            film.read(uri, read, turn.way)
        }
    }
    LaunchedEffect(film.strip.frame) { film.strip.goes() }
    LaunchedEffect(film.late) { if (film.late > 0) animate(0f, 1f, 0f, spring(1f, 500f)) { v, _ -> film.lit = v } }
    if (none == null && pic == null && !film.any) { onHigh(0); return }
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
    val shape = RoundedCornerShape(14.dp)
    val vacant = if (none != null) 1f / PICTURE_SHAPE else 0f
    val gap = 6.dp
    val edge = remember { Path() }
    Box(
        modifier
            .fillMaxWidth()
            .layout { m, c ->
                film.shown
                val w = c.maxWidth
                val at = film.strip.place
                val a = floor(at).toInt()
                val h = lerpF(film.high(a, w, vacant), film.high(a + 1, w, vacant), at - a).roundToInt().coerceAtLeast(0)
                val p = m.measure(Constraints.fixed(w, h))
                onHigh(h)
                layout(w, h) { p.place(0, 0) }
            }
            .semantics { contentDescription = "صورة السطر" }
            .clip(shape)
            .drawBehind {
                film.shown
                val at = film.strip.place
                val a = floor(at).toInt()
                val space = gap.toPx()
                val top = film.high(a, size.width.roundToInt(), vacant)
                val moves = at > a
                fun lay(k: Int, y: Float) {
                    val h = film.high(k, size.width.roundToInt(), vacant).roundToInt()
                    if (h <= 0 || y >= size.height || y + h <= 0f) return
                    val b = film.at(k)
                    val round = CornerRadius(14.dp.toPx())
                    if (b == null) { drawRoundRect(empty, Offset(0f, y), Size(size.width, h.toFloat()), round); return }
                    val lit = if (k == film.strip.frame) film.lit else 1f
                    if (lit < 1f) drawRoundRect(empty, Offset(0f, y), Size(size.width, h.toFloat()), round)
                    fun picture() = drawImage(b, dstOffset = IntOffset(0, y.roundToInt()), dstSize = IntSize(size.width.roundToInt(), h), alpha = lit)
                    // (still, the place's own corners are the picture's; on its way each has its own)
                    if (!moves) picture()
                    else {
                        edge.rewind()
                        edge.addRoundRect(RoundRect(0f, y.roundToInt().toFloat(), size.width, y.roundToInt().toFloat() + h, round))
                        clipPath(edge) { picture() }
                    }
                }
                val y = -(at - a) * (top + space)
                lay(a, y)
                if (moves) lay(a + 1, y + top + space)
            },
        contentAlignment = Alignment.Center
    ) { if (none != null && pic == null) Hint(none, Modifier.alpha(0.9f)) }
}

/** The pictures of [LinePicture], by the frame of its strip each is on. */
@Stable
private class Film(uri: android.net.Uri?, first: ImageBitmap?) {
    val strip = Strip()
    private class One(var uri: android.net.Uri?, var pic: ImageBitmap?, var there: Boolean)
    private val frames = HashMap<Int, One>().apply { put(0, One(uri, first, uri != null)) }
    private var wanted: android.net.Uri? = uri
    /** Counts what comes, for whoever lays it out and draws it. */
    var shown by mutableIntStateOf(0); private set
    /** How clear a picture is that has come to an empty place. */
    var lit by mutableFloatStateOf(1f)
    var late by mutableIntStateOf(0); private set

    val any: Boolean get() { shown; return frames[strip.frame]?.there == true || strip.place != strip.frame.toFloat() }
    fun has(uri: android.net.Uri) = frames[strip.frame]?.let { it.uri == uri && it.pic != null } == true
    fun at(k: Int): ImageBitmap? = frames[k]?.pic
    fun high(k: Int, w: Int, vacant: Float): Float {
        val f = frames[k] ?: frames[strip.frame]
        val b = f?.pic ?: return if (f?.there == true) w / PICTURE_SHAPE else w * vacant
        return w * b.height / b.width.coerceAtLeast(1).toFloat()
    }

    private fun next(one: One, way: Int) {
        strip.step(if (way < 0) -1 else 1)
        frames[strip.frame] = one
        frames.keys.removeAll { abs(it - strip.frame) > 3 }
        lit = 1f; shown++
    }
    /** The line's picture is [uri]'s now, [ready] if it has been read. */
    fun wants(uri: android.net.Uri?, ready: ImageBitmap?, way: Int) {
        wanted = uri
        val now = frames[strip.frame]
        when {
            now?.uri == uri -> if (ready != null && now?.pic !== ready) { now?.pic = ready; shown++ }
            uri == null -> next(One(null, null, false), way)
            ready != null -> next(One(uri, ready, true), way)
            // (not read yet: the one there is stays until it is)
        }
    }
    /** It is long in coming: its place is there, empty, rather than another line's picture. */
    fun empty(uri: android.net.Uri, way: Int) { if (uri == wanted && frames[strip.frame]?.uri != uri) next(One(uri, null, true), way) }
    fun read(uri: android.net.Uri, pic: ImageBitmap?, way: Int) {
        if (uri != wanted) return
        val now = frames[strip.frame]
        if (now?.uri == uri) { if (now.pic == null && pic != null) { now.pic = pic; lit = 0f; late++; shown++ } }
        else next(One(uri, pic, true), way)
    }
}

/** The shape of a strip of the subtitle's place, until its picture is read. */
private const val PICTURE_SHAPE = 5.8f

/** The pictures of the lines beside the open one, read before they are asked for. */
@Composable
internal fun ReadAhead(ed: SubtitleEditor, at: Int?, widthPx: Int) {
    val context = LocalContext.current
    LaunchedEffect(at, ed.pics, widthPx) {
        if (at == null || ed.pics.isEmpty()) return@LaunchedEffect
        delay(40)
        for (d in intArrayOf(1, -1, 2, 3, -2)) ed.cues.getOrNull(at + d)?.let { c -> ed.picFor(c.e)?.let { PictureLoader.load(context, it.uri, widthPx) } }
    }
}

/** The figures of one writing, each laid out once: for all that is written with them. */
@Stable
internal class Figures(private val measurer: TextMeasurer, private val style: TextStyle) {
    private val faces = HashMap<Char, TextLayoutResult>()
    fun face(c: Char) = faces.getOrPut(c) { measurer.measure(c.toString(), style, softWrap = false, maxLines = 1) }
}

@Composable
internal fun rememberFigures(style: TextStyle): Figures {
    val measurer = rememberTextMeasurer(0)
    val plain = style.copy(color = Color.Unspecified, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr)
    return remember(plain, measurer) { Figures(measurer, plain) }
}

/**
 * Figures that turn over as they change, each in its own place, up for more and down for less; the ones that stay, stay. [text] is
 * read from the left (a time, a number).
 */
@Composable
internal fun RollText(text: String, figures: Figures, color: Color, modifier: Modifier = Modifier) {
    fun face(c: Char) = figures.face(c)
    val on = remember { mutableFloatStateOf(1f) }
    val was = remember { arrayOf(text, text) }   // before, now
    var turns by remember { mutableIntStateOf(0) }
    val up = remember { booleanArrayOf(true) }
    remember(text) {
        if (text != was[1]) {
            was[0] = was[1]; was[1] = text
            up[0] = (text.filter(Char::isDigit).toLongOrNull() ?: 0L) >= (was[0].filter(Char::isDigit).toLongOrNull() ?: 0L)
            on.floatValue = 0f; turns++
        }
        0
    }
    LaunchedEffect(turns) { if (on.floatValue < 1f) animate(0f, 1f, 0f, spring(1f, 520f, 0.002f)) { v, _ -> on.floatValue = v } }
    val said by rememberUpdatedState(AnnotatedString(text))
    Layout(
        content = {},
        modifier = modifier
            .semantics { this.text = said }
            .drawBehind {
                val now = was[1]; val old = was[0]
                val t = on.floatValue
                val go = size.height * 0.62f * (if (up[0]) 1f else -1f)
                var x = 0f
                val wide = now.sumOf { face(it).size.width }
                val s = if (wide > size.width) size.width / wide else 1f
                clipRect(-2f, 0f, size.width + 2f, size.height) { withTransform({ if (s < 1f) scale(s, s, Offset(0f, size.height / 2f)) }) {
                    for (i in now.indices) {
                        val f = face(now[i])
                        // counted from the right: units stand under units
                        val b = old.getOrNull(old.length - (now.length - i))
                        if (t >= 1f || b == now[i]) drawText(f, color, Offset(x, 0f))
                        else {
                            if (b != null && t < 0.7f) { val g = face(b); drawText(g, color, Offset(x + (f.size.width - g.size.width) / 2f, -go * t), alpha = (1f - t / 0.7f).coerceIn(0f, 1f)) }
                            drawText(f, color, Offset(x, go * (1f - t)), alpha = ((t - 0.15f) / 0.75f).coerceIn(0f, 1f))
                        }
                        x += f.size.width
                    }
                } }
            }
    ) { _, c ->
        val w = text.sumOf { face(it).size.width }
        val h = face('0').size.height
        layout(w.coerceIn(c.minWidth, max(c.minWidth, c.maxWidth)), h.coerceIn(c.minHeight, max(c.minHeight, c.maxHeight))) {}
    }
}
