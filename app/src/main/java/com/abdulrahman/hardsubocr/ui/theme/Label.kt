package com.abdulrahman.hardsubocr.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.roundToInt

// ============================================================================ short labels
//
// 3.0.57: one way for every short label of the app — a title, a button, a tab, a segment, a tile, a row of a menu: Thmanyah's
// tail on its word, and the whole of it seen on every screen. (Titles had the tail and were cut where a phone's display size left
// them no room; segments, buttons and menus were written without it so as not to be.) Where the room is short the label is
// written a little smaller, tail and all, and the labels beside it with it, so that a row of them is of one size; a label of
// several words may take a second line where its place has one. The tail goes only where a label would be too small to read with
// it, and no word is ever cut.

/** How small a label may be written for its tail to stay, of its size as designed (the phone's own text size not counted). */
private const val LEAST = 0.80f
/** Smaller than this on one line, a label goes on to a second one, where its place has it. */
private const val TWO_LINES = 0.88f
private const val STEP = 0.02f

private fun tail(text: String, there: Boolean): AnnotatedString {
    val at = if (there) Swash.word(text) else null
    return if (at == null) AnnotatedString(text)
    else buildAnnotatedString { append(text); addStyle(SpanStyle(fontFeatureSettings = Swash.FEATURE), at.first, at.last + 1) }
}

/** How the labels of a place are written: how large, on how many lines, with the tail or without. */
internal class Written(val scale: Float, val lines: Int, val tail: Boolean)

/**
 * Labels that stand side by side in places of one width (a control's segments, a row of tiles): measured together, each once, and
 * written at one size.
 */
@Stable
class LabelSet internal constructor(
    texts: List<String>, thmanyah: Boolean,
    private val style: TextStyle, private val measurer: TextMeasurer, private val density: Density, private val direction: LayoutDirection
) {
    private val words = arrayOf(texts.map { tail(it, thmanyah) }, texts.map { AnnotatedString(it) })
    private val wide = arrayOfNulls<FloatArray>(2)
    private val split = arrayOfNulls<FloatArray>(2)
    private val made = HashMap<Long, Written>()
    private val laid = HashMap<Long, TextLayoutResult>()

    /** The size [style] is designed at over the size it is shown at: a phone set to large text has more to give before a tail goes. */
    private val least = (LEAST * style.fontSize.value * density.density / with(density) { style.fontSize.toPx() }.coerceAtLeast(1f)).coerceAtMost(LEAST)

    private fun lay(t: AnnotatedString, scale: Float, lines: Int, most: Int): TextLayoutResult = measurer.measure(
        t, style.copy(fontSize = style.fontSize * scale, lineHeight = style.fontSize * (scale * 1.35f)),
        overflow = TextOverflow.Clip, softWrap = lines > 1, maxLines = lines,
        constraints = if (lines > 1) Constraints(maxWidth = most) else Constraints(), layoutDirection = direction, density = density
    )

    /** Label [k] as it is written. One line is laid out at its own width, once for each size it takes: a place that changes its width only asks which of them fits. */
    internal fun laid(k: Int, how: Written, scale: Float, width: Int): TextLayoutResult {
        val key = ((scale * 1000).roundToInt().toLong() * 4096 + k) * 4 + (if (how.tail) 1 else 0) + (if (how.lines > 1) 2 + (width.toLong() shl 36) else 0L)
        return laid.getOrPut(key) { lay(words[if (how.tail) 0 else 1][k], scale, how.lines, width) }
    }

    /** Label [k] on one line at its own size, to be drawn by whoever moves it from place to place. */
    internal fun whole(k: Int): TextLayoutResult = laid(k, Written(1f, 1, true), 1f, 0)

    /** How wide [text] is, one of them, px; 0 when it is not. */
    internal fun wide(text: String): Float = words[1].indexOfFirst { it.text == text }.let { if (it < 0) 0f else whole(it).size.width.toFloat() }

    /** How wide each is on one line; and how narrow its place may be with two. */
    private fun one(tail: Boolean): FloatArray = (if (tail) 0 else 1).let { i -> wide[i] ?: FloatArray(words[i].size) { k -> laid(k, Written(1f, 1, tail), 1f, 0).size.width.toFloat() }.also { wide[i] = it } }
    private fun two(tail: Boolean): FloatArray = (if (tail) 0 else 1).let { i ->
        split[i] ?: FloatArray(words[i].size) { k ->
            val t = words[i][k]
            var best = one(tail)[k]
            for (at in 1 until t.length - 1) if (t[at] == ' ') best = minOf(best, maxOf(lay(t.subSequence(0, at), 1f, 1, 0).size.width, lay(t.subSequence(at + 1, t.length), 1f, 1, 0).size.width).toFloat())
            best
        }.also { split[i] = it }
    }

    private fun fit(width: Int, each: FloatArray, tail: Boolean, lines: Int): Float {
        val k = each.indices.maxByOrNull { each[it] } ?: return 1f
        if (each[k] <= width) return 1f
        var s = floor(width / each[k] / STEP) * STEP
        // (a phone's large text does not shrink in step with its size)
        while (s > STEP && !fits(laid(k, Written(s, lines, tail), s, width), width)) s -= STEP
        return s
    }

    /** How large they were written last, over the size they are designed at. */
    internal var scale = 1f; private set

    /** How they are all written in places [width] px wide that have [lines] lines. */
    internal fun of(width: Int, lines: Int): Written = written(width, lines).also { scale = it.scale }
    private fun written(width: Int, lines: Int): Written = made.getOrPut(width.toLong() * 8 + lines) {
        if (width == Constraints.Infinity) return@getOrPut Written(1f, 1, true)
        for (tail in booleanArrayOf(true, false)) {
            val a = fit(width, one(tail), tail, 1)
            if (a >= TWO_LINES) return@getOrPut Written(a, 1, tail)
            val b = if (lines > 1) fit(width, two(tail), tail, 2) else 0f
            if (maxOf(a, b) >= least || !tail) return@getOrPut if (b > a) Written(b, 2, tail) else Written(a.coerceAtLeast(STEP), 1, tail)
        }
        Written(1f, 1, false)
    }
}

/** Whether [r] stands whole in a place [width] px wide: nothing cut, no word broken («منخف» / «ض»). */
private fun fits(r: TextLayoutResult, width: Int): Boolean {
    if (r.size.width > width || r.didOverflowHeight || r.didOverflowWidth) return false
    val text = r.layoutInput.text
    for (i in 0 until r.lineCount - 1) {
        val end = r.getLineEnd(i, visibleEnd = false)
        if (end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()) return false
    }
    return true
}

/** The labels [texts] of one place, to be written at one size ([Label]'s `among`). [weight] is the heaviest any of them takes. */
@Composable
fun rememberLabels(texts: List<String>, fontSize: TextUnit, weight: FontWeight? = null): LabelSet =
    rememberLabels(texts, LocalTextStyle.current.merge(TextStyle(color = Color.Unspecified, fontSize = fontSize, fontWeight = weight)))

@Composable
fun rememberLabels(texts: List<String>, style: TextStyle, tail: Boolean = true): LabelSet {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val thmanyah = tail && MaterialTheme.typography.titleMedium.fontFamily != null
    return remember(texts, style, measurer, density, direction, thmanyah) { LabelSet(texts, thmanyah, style, measurer, density, direction) }
}

/**
 * A short label (see above). [lines] how many lines its place has; [among] the labels it stands among, written at one size with it;
 * [tail] false for quiet words under a title, which are only kept whole.
 * Its height follows its size, so that large system text does not push it out of a short place.
 */
@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    align: TextAlign? = null,
    lines: Int = 1,
    among: LabelSet? = null,
    tail: Boolean = true
) {
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val high = if (fontSize.isSpecified) fontSize else if (style.fontSize.isSpecified) style.fontSize else 14.sp
    val alone = rememberLabels(remember(text) { listOf(text) }, style.merge(TextStyle(color = Color.Unspecified, fontSize = high, fontWeight = fontWeight, textAlign = align ?: TextAlign.Unspecified)), tail)
    val said = remember(text) { AnnotatedString(text) }
    val shown = remember { mutableStateOf<TextLayoutResult?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val policy = remember(alone, among, lines) { LabelPolicy(alone, among, lines, shown) }
    Layout(
        content = {},
        modifier = modifier
            .semantics {
                this.text = said
                getTextLayoutResult { all -> shown.value?.let { all.add(it) } ?: false }
            }
            .drawBehind {
                val r = shown.value ?: return@drawBehind
                // where its place is wider than it is
                val room = size.width - r.size.width
                val x = if (room < 1f) 0f else when (align) { TextAlign.Center -> room / 2f; TextAlign.End, TextAlign.Left -> if (align == TextAlign.Left || rtl) 0f else room; else -> if (rtl) room else 0f }
                drawText(r, color = ink, topLeft = Offset(x, 0f))
            },
        measurePolicy = policy
    )
}

private class LabelPolicy(val alone: LabelSet, val among: LabelSet?, val lines: Int, val shown: MutableState<TextLayoutResult?>) : MeasurePolicy {
    private fun laid(width: Int): TextLayoutResult {
        val how = (among ?: alone).of(width, lines)
        var scale = how.scale
        while (true) {
            val r = alone.laid(0, how, scale, width)
            if (scale <= STEP * 2 || width == Constraints.Infinity || fits(r, width)) return r
            scale -= STEP
        }
    }

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val r = laid(constraints.maxWidth)
        if (shown.value !== r) shown.value = r
        return layout(
            constraints.constrainWidth(r.size.width), constraints.constrainHeight(r.size.height),
            mapOf(FirstBaseline to r.firstBaseline.roundToInt(), LastBaseline to r.lastBaseline.roundToInt())
        ) {}
    }

    // (asked, not laid out: what is drawn stays as it is)
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = laid(Constraints.Infinity).size.width
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = laid(Constraints.Infinity).size.width
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = laid(width).size.height
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = laid(width).size.height
}

/** What there is to say of something, the most of it first: the first of [texts] that its place holds whole. The last one ends in dots where even it is too long. */
@Composable
fun OneOf(texts: List<String>, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val plain = style.merge(TextStyle(color = Color.Unspecified))
    val measurer = rememberTextMeasurer(texts.size + 1)
    val shown = remember { mutableStateOf<TextLayoutResult?>(null) }
    val said = remember(texts) { AnnotatedString(texts.first()) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Layout(
        content = {},
        modifier = modifier
            .semantics { this.text = said; getTextLayoutResult { all -> shown.value?.let { all.add(it) } ?: false } }
            .drawBehind { shown.value?.let { drawText(it, ink, Offset(if (rtl) size.width - it.size.width else 0f, 0f)) } }
    ) { _, c ->
        val most = c.maxWidth
        val r = texts.firstNotNullOfOrNull { t -> measurer.measure(t, plain, softWrap = false, maxLines = 1).takeIf { it.size.width <= most } }
            ?: measurer.measure(texts.last(), plain, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = most))
        if (shown.value !== r) shown.value = r
        layout(c.constrainWidth(r.size.width), c.constrainHeight(r.size.height), mapOf(FirstBaseline to r.firstBaseline.roundToInt(), LastBaseline to r.lastBaseline.roundToInt())) {}
    }
}
