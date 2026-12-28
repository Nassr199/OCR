package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import kotlin.math.max
import kotlin.math.roundToInt

// ============================================================================ the colours of a script (3.0.59)

/** A colour of the format (0xAABBGGRR, the alpha 0 where it is opaque) for the screen. */
internal fun assColor(c: Int): Color = Color(AssColor.toArgb(c))

/** The squares behind what can be seen through. */
internal fun DrawScope.squares(at: Rect, side: Float) {
    if (side < 0.5f || at.isEmpty) return
    drawRect(Color.White, at.topLeft, at.size)
    var y = at.top; var j = 0
    while (y < at.bottom) {
        var x = at.left + if (j % 2 == 0) 0f else side
        while (x < at.right) { drawRect(Color(0xFFC9CDD3), Offset(x, y), Size(minOf(side, at.right - x), minOf(side, at.bottom - y))); x += 2 * side }
        y += side; j++
    }
}

/** A colour as a round drop: half of it over squares where it lets something through. */
internal fun DrawScope.drop(c: Int, at: Offset, r: Float, ring: Color) {
    val whole = assColor(AssColor.withAlpha(c, 0))
    if (AssColor.alpha(c) == 0) drawCircle(whole, r, at)
    else {
        clipPath(Path().apply { addOval(Rect(at, r)) }) {
            squares(Rect(at, r), r / 1.6f)
            drawRect(assColor(c), at - Offset(r, r), Size(2 * r, 2 * r))
            drawRect(whole, at - Offset(r, r), Size(r, 2 * r))
        }
    }
    drawCircle(ring, r - 0.5.dp.toPx(), at, style = Stroke(1.dp.toPx()))
}

/** The four colours of the text side by side, the one that is set marked. */
@Composable
internal fun ColorTabs(names: List<String>, colors: List<Int?>, at: Int, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val labels = rememberLabels(names, 12.sp, FontWeight.Bold)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEachIndexed { k, n ->
            val on = k == at
            val lit by animateFloatAsState(if (on) 1f else 0f, Motion.quick(), label = "colorTab")
            Row(
                Modifier
                    .weight(1f).height(38.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(13.dp))
                    .drawBehind {
                        drawRect(ink.copy(alpha = 0.055f)); drawRect(scheme.primary.copy(alpha = 0.17f * lit))
                        if (lit > 0f) drawRoundRect(scheme.primary.copy(alpha = 0.8f * lit), Offset(0.8.dp.toPx(), 0.8.dp.toPx()), Size(size.width - 1.6.dp.toPx(), size.height - 1.6.dp.toPx()), CornerRadius(12.2.dp.toPx()), Stroke(1.6.dp.toPx()))
                    }
                    .selectable(selected = on, role = Role.RadioButton) { onPick(k) }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
            ) {
                Box(Modifier.size(16.dp).drawBehind { colors[k]?.let { drop(it, center, size.width / 2f, ink.copy(alpha = 0.35f)) } ?: drawCircle(ink.copy(alpha = 0.5f), style = Stroke(1.2.dp.toPx())) })
                Spacer(Modifier.width(5.dp))
                Label(n, color = if (on) scheme.primary else ink, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, among = labels)
            }
        }
    }
}

/** The colour as it is chosen: its hue is kept where grey and black have none. */
@Stable
private class Hsv(c: Int) {
    var h by mutableFloatStateOf(0f); var s by mutableFloatStateOf(0f); var v by mutableFloatStateOf(0f); var a by mutableFloatStateOf(1f)
    init { from(c) }
    fun from(c: Int) {
        val x = FloatArray(3)
        android.graphics.Color.RGBToHSV(AssColor.red(c), AssColor.green(c), AssColor.blue(c), x)
        if (x[1] > 0.002f && x[2] > 0.002f) h = x[0]
        if (x[2] > 0.002f) s = x[1]
        v = x[2]
        a = 1f - AssColor.alpha(c) / 255f
    }
    fun color(): Int { val c = android.graphics.Color.HSVToColor(floatArrayOf(h.coerceIn(0f, 360f), s, v)); return AssColor.of(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF, Math.round((1f - a) * 255)) }
}

/** How a tool takes a colour from the film: whether it is at it now, and what begins and ends it. */
internal class FromFilm(val on: Boolean, val toggle: () -> Unit)

/**
 * A colour set by hand: how full and how light on the plane, its hue and how much it lets through on the two bands beside it, its
 * number, and the ones used before. [film]: from the film's picture; null where there is none.
 */
@Composable
internal fun ColorPicker(color: Int, used: List<Int>, onHold: () -> Unit, onColor: (Int) -> Unit, film: FromFilm?, high: Dp = 128.dp) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val hsv = remember { Hsv(color) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(color) { if (!held && hsv.color() != color) hsv.from(color) }
    val act by rememberUpdatedState(onColor)
    val holds by rememberUpdatedState(onHold)
    fun Modifier.slides(move: (Float, Float) -> Unit) = pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false)
            d.consume(); held = true; holds()
            fun at(p: Offset) { move((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f)); act(hsv.color()) }
            at(d.position)
            try {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                    c.consume()
                    if (!c.pressed) break
                    at(c.position)
                }
            } finally { held = false }
        }
    }
    val round = 14.dp
    val edge = ink.copy(alpha = 0.18f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().height(high), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "التشبع والسطوع" }.clip(androidx.compose.foundation.shape.RoundedCornerShape(round))
                    .slides { x, y -> hsv.s = x; hsv.v = 1f - y }
                    .drawBehind {
                        drawRect(Color.hsv(hsv.h.coerceIn(0f, 360f), 1f, 1f))
                        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        drawRoundRect(edge, cornerRadius = CornerRadius(round.toPx()), style = Stroke(1.dp.toPx()))
                        val r = 9.dp.toPx()
                        val p = Offset((hsv.s * size.width).coerceIn(r, size.width - r), ((1f - hsv.v) * size.height).coerceIn(r, size.height - r))
                        thumb(p, r, assColor(AssColor.withAlpha(hsv.color(), 0)))
                    }
            )
            Box(
                Modifier.width(26.dp).fillMaxHeight().semantics { contentDescription = "درجة اللون" }.clip(androidx.compose.foundation.shape.RoundedCornerShape(13.dp))
                    .slides { _, y -> hsv.h = y * 360f }
                    .drawWithCache {
                        // (six steps, each from one full colour to the next. A single gradient of seven colours is another program for the GPU, one
                        // that looks its colours up by a number it works out for every point: an emulator's own graphics fell over in it)
                        val at = (0..6).map { (size.height * it / 6).roundToInt().toFloat() }
                        val full = (0..6).map { Color.hsv(it % 6 * 60f, 1f, 1f) }
                        val steps = (0..5).map { Brush.verticalGradient(listOf(full[it], full[it + 1]), at[it], at[it + 1]) }
                        onDrawBehind { steps.forEachIndexed { k, b -> drawRect(b, Offset(0f, at[k]), Size(size.width, at[k + 1] - at[k])) }; val r = 10.dp.toPx(); thumb(Offset(size.width / 2f, (hsv.h / 360f * size.height).coerceIn(r + 2, size.height - r - 2)), r, Color.hsv(hsv.h.coerceIn(0f, 359.9f), 1f, 1f)) }
                    }
            )
            Box(
                Modifier.width(26.dp).fillMaxHeight().semantics { contentDescription = "الشفافية" }.clip(androidx.compose.foundation.shape.RoundedCornerShape(13.dp))
                    .slides { _, y -> hsv.a = 1f - y }
                    .drawBehind {
                        val c = assColor(AssColor.withAlpha(hsv.color(), 0))
                        squares(Rect(Offset.Zero, size), size.width / 4f)
                        drawRect(Brush.verticalGradient(listOf(c, c.copy(alpha = 0f))))
                        drawRoundRect(edge, cornerRadius = CornerRadius(13.dp.toPx()), style = Stroke(1.dp.toPx()))
                        val r = 10.dp.toPx()
                        thumb(Offset(size.width / 2f, ((1f - hsv.a) * size.height).coerceIn(r + 2, size.height - r - 2)), r, c.copy(alpha = hsv.a.coerceIn(0f, 1f)), through = true)
                    }
            )
        }
    }
    Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (film != null) {
            val lit by animateFloatAsState(if (film.on) 1f else 0f, Motion.quick(), label = "dropper")
            Row(
                Modifier.height(36.dp).drawBehind { drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(12.dp.toPx())); drawRoundRect(scheme.primary.copy(alpha = lit), cornerRadius = CornerRadius(12.dp.toPx())) }
                    .tapped(null, 12.dp) { film.toggle() }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val c = androidx.compose.ui.graphics.lerp(ink, scheme.onPrimary, lit)
                Icon(AppIcons.Dropper, null, Modifier.size(17.dp), tint = c)
                Spacer(Modifier.width(6.dp))
                Label("من الفيديو", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c)
            }
        }
        HexField(color, Modifier.width(92.dp)) { holds(); act(it) }
        // (as the format counts it, turned round: 0% is opaque)
        Text(Words.ltr("${AssWords.percent(AssColor.alpha(color))}%"), Modifier.semantics { contentDescription = "الشفافية ${AssWords.percent(AssColor.alpha(color))}%" }, color = ink.copy(alpha = 0.62f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(40.dp, 28.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).drawBehind {
            if (AssColor.alpha(color) > 0) squares(Rect(Offset.Zero, size), size.height / 4f)
            drawRect(assColor(color)); drawRoundRect(edge, cornerRadius = CornerRadius(9.dp.toPx()), style = Stroke(1.dp.toPx()))
        })
    }
    if (used.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (c in used) Box(
            Modifier.size(34.dp).tapped("لون \u2066#${AssColor.hex(c)}\u2069", 17.dp) { holds(); act(c) }
                .drawBehind { drop(c, center, 12.dp.toPx(), ink.copy(alpha = 0.3f)); if (c == color) drawCircle(scheme.primary, 15.dp.toPx(), center, style = Stroke(1.8.dp.toPx())) }
        )
    }
}

private fun DrawScope.thumb(p: Offset, r: Float, c: Color, through: Boolean = false) {
    if (through) clipPath(Path().apply { addOval(Rect(p, r)) }) { squares(Rect(p, r), r / 2f) }
    drawCircle(c, r, p)
    drawCircle(Color.Black.copy(alpha = 0.28f), r + 0.6.dp.toPx(), p, style = Stroke(1.dp.toPx()))
    drawCircle(Color.White, r - 1.dp.toPx(), p, style = Stroke(2.2.dp.toPx()))
}

/** The colour's number, #RRGGBB, as everybody writes it. */
@Composable
private fun HexField(color: Int, modifier: Modifier, onColor: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val focus = LocalFocusManager.current
    var on by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(AssColor.hex(color)) }
    LaunchedEffect(color, on) { if (!on) text = AssColor.hex(color) }
    BasicTextField(
        text, { v -> text = v.trim().trimStart('#').filter { Character.digit(it, 16) >= 0 }.take(6).uppercase(); if (text.length == 6) AssColor.fromHex(text, color)?.let { if (it != color) onColor(it) } },
        modifier.height(36.dp).semantics { contentDescription = "رمز اللون" }.onFocusChanged { on = it.isFocused },
        textStyle = TextStyle(color = ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr, textAlign = TextAlign.Left),
        singleLine = true, cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { inner ->
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier.drawBehind { drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(12.dp.toPx())); if (on) drawRoundRect(scheme.primary, cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(1.6.dp.toPx())) }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) { Text("#", color = ink.copy(alpha = 0.5f), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.width(3.dp)); Box(Modifier.weight(1f)) { inner() } }
            }
        }
    )
}
