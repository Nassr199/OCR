@file:OptIn(ExperimentalMaterial3Api::class)

package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.OneOf
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

// ============================================================================ motion

/**
 * One motion language for the whole app: short, calm, no bounce on content. 3.0.27: on the springs of
 * Material 3's motion scheme — spatial springs move and resize (damping 0.9), effects springs fade —
 * and every size has one animation only: a card that grows does not also chase its content's growth.
 */
object Motion {
    const val FAST = 160
    const val NORMAL = 240
    /** Page to page (Material shared axis): 300 ms, 30 dp. */
    const val PAGE = 300
    val AXIS_DISTANCE = 30.dp
    /** Moves and resizes: between Material's default (700) and slow (300) spatial springs. */
    fun <T> soft() = spring<T>(dampingRatio = 0.9f, stiffness = 500f)
    fun <T> quick() = tween<T>(NORMAL, easing = FastOutSlowInEasing)
    /** Sizes: [soft] settling on whole pixels, so a card stops growing when it looks stopped. */
    val size = spring(dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = IntSize.VisibilityThreshold)

    /**
     * Content that opens under a header: the space opens on [size], clipping the content, which fades
     * in as the space reaches it; closing, the space folds on the same spring while the content fades.
     * The container around it must not animate its own size as well.
     */
    fun expandIn(): EnterTransition =
        expandVertically(size, expandFrom = Alignment.Top) + fadeIn(tween(200, easing = LinearOutSlowInEasing))

    fun collapseOut(): ExitTransition =
        shrinkVertically(size, shrinkTowards = Alignment.Top) + fadeOut(tween(180, easing = FastOutLinearInEasing))

    /**
     * Material fade-through between tabs and between the states of a card: the old content fades out
     * in 90 ms, the new one fades in and grows from 94 %.
     */
    fun fadeThrough(): ContentTransform = ContentTransform(
        fadeIn(tween(220, delayMillis = 90, easing = LinearOutSlowInEasing)) +
            scaleIn(tween(280, delayMillis = 90, easing = FastOutSlowInEasing), initialScale = 0.94f),
        fadeOut(tween(90, easing = FastOutLinearInEasing)),
        // the space changes on the same spring as every size in the app
        sizeTransform = SizeTransform { _, _ -> size }
    )

    /**
     * Material shared-axis X between the steps of one page. Forward moves along the reading direction: the new step
     * comes from the end side (from the left in Arabic) while the old one fades out in the first 90 ms; back is the mirror image.
     */
    fun sharedAxisX(forward: Boolean, rtl: Boolean, distancePx: Int): ContentTransform {
        val sign = (if (forward) 1 else -1) * (if (rtl) -1 else 1)
        val enter = slideInHorizontally(tween(PAGE, easing = FastOutSlowInEasing)) { sign * distancePx } +
            fadeIn(tween(PAGE - 90, delayMillis = 90, easing = LinearOutSlowInEasing))
        val exit = slideOutHorizontally(tween(PAGE, easing = FastOutSlowInEasing)) { -sign * distancePx } +
            fadeOut(tween(90, easing = FastOutLinearInEasing))
        return enter togetherWith exit
    }
}

/** Slight press-in feedback for big tappable surfaces. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, Motion.soft(), label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }
}

// ============================================================================ surfaces

/**
 * A card as a slab of liquid glass (glass-card.tsx): translucent tinted surface over the app's
 * ambient aura with a luminous top reflection sheen, subtle inner edge depth, crisp hairline
 * border, and directional Glisse specular bezel shine on upper-left and lower-right corners.
 * Drawn directly on Canvas (zero nested GraphicsLayer / RenderEffect inside the shell backdrop)
 * so every screen renders immediately on frame 1 at full frame rate.
 */
@Composable
fun Modifier.glassCard(shape: Shape = RoundedCornerShape(24.dp), @Suppress("UNUSED_PARAMETER") refract: Boolean = true): Modifier = glassCard({ shape }, null)

/**
 * 3.0.56: [corners] is read as the card is drawn: corners that move are drawn anew at each step, and nothing is made or laid out
 * for them. While [ahead] draws, the card does not cut off what lies past its edge (what it is to open to, drawn unseen).
 */
@Composable
private fun Modifier.glassCard(corners: () -> Shape, ahead: Early?): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val cardColor = scheme.surfaceContainer
    val fill = cardColor.copy(alpha = if (dark) 0.78f else 0.74f)
    val topSheen = Color.White.copy(alpha = if (dark) 0.065f else 0.42f)
    val bottomShade = Color.Black.copy(alpha = if (dark) 0.14f else 0.03f)
    val borderCol = if (dark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.82f)
    val outerEdge = if (dark) Color.Black.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.05f)
    val shineHigh = Color.White.copy(alpha = if (dark) 0.28f else 0.78f)
    val shineLow = Color.White.copy(alpha = if (dark) 0.02f else 0.08f)
    val shineEcho = Color.White.copy(alpha = if (dark) 0.15f else 0.44f)
    return this
        .graphicsLayer { shape = corners(); clip = ahead?.now != true }
        .drawBehind {
            val outline = corners().createOutline(size, layoutDirection, this)
            drawOutline(outline, fill)
            // Luminous top glass sheen fading cleanly into the translucent body.
            drawOutline(outline, Brush.verticalGradient(listOf(topSheen, Color.Transparent), 0f, size.height * 0.42f))
            // Subtle lower inner edge depth for physical slab thickness.
            drawOutline(outline, Brush.verticalGradient(listOf(Color.Transparent, bottomShade), size.height * 0.65f, size.height))
            // Crisp outer hairline + inner frosted border + directional Glisse specular rim along the exact outline.
            drawOutline(outline, outerEdge, style = Stroke(1.35.dp.toPx()))
            drawOutline(outline, borderCol, style = Stroke(0.95.dp.toPx()))
            drawOutline(
                outline,
                Brush.linearGradient(
                    listOf(shineHigh, shineLow, shineEcho),
                    Offset.Zero,
                    Offset(size.width, size.height)
                ),
                style = Stroke(1.15.dp.toPx())
            )
        }
}

/**
 * A card's place in a [Deck]: whether it is the open one, what it is set to (shown under its title),
 * whether that is ready, how to open or close it, its corners in the deck and its mark. A [SectionCard]
 * under one becomes a card of the deck; the cards inside it are not.
 */
class DeckSlot(
    val open: Boolean,
    val summary: String,
    val ok: Boolean?,
    val onToggle: () -> Unit,
    /** As they are now: read as the card is drawn. */
    val corners: () -> Shape = { RoundedCornerShape(24.dp) },
    val icon: ImageVector? = null
)

val LocalDeckSlot = androidx.compose.runtime.compositionLocalOf<DeckSlot?> { null }

/**
 * 3.0.27: cards joined into one group, as Material 3 Expressive groups a list: 3 dp apart, round
 * outside (24 dp) and nearly square where they meet (6 dp). The open card steps out of the group —
 * the gaps on both sides of it widen to 14 dp and its corners round — while its content opens; the
 * one closing steps back in. Gaps, corners and sizes all move on the same spring. Opening a card
 * brings it into view.
 *
 * 3.0.56: the gaps are read as the deck is laid out and the corners as a card is drawn. (Read as the deck was made, every step
 * of the movement made the deck and its cards anew, their titles and marks too.)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Deck(
    open: Int,
    count: Int,
    summaries: List<String>,
    ready: List<Boolean?>,
    icons: List<ImageVector?>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
    card: @Composable (Int) -> Unit
) {
    val big = 24.dp
    val small = 6.dp
    val requesters = remember(count) { List(count) { BringIntoViewRequester() } }
    var shown by remember { mutableStateOf(open) }
    val toggle by rememberUpdatedState(onToggle)
    LaunchedEffect(open) {
        // only when a card is opened by hand, not when the tab first shows the deck
        if (open != shown && open in 0 until count) requesters[open].bringIntoView()
        shown = open
    }
    Column(modifier.fillMaxWidth()) {
        for (k in 0 until count) {
            if (k > 0) {
                val gap = animateDpAsState(if (open == k || open == k - 1) 14.dp else 3.dp, Motion.soft(), label = "deckGap$k")
                Spacer(Modifier.layout { _, c -> layout(c.minWidth, gap.value.roundToPx()) { } })
            }
            val top = animateDpAsState(if (k == 0 || open == k || open == k - 1) big else small, Motion.soft(), label = "deckTop$k")
            val bottom = animateDpAsState(if (k == count - 1 || open == k || open == k + 1) big else small, Motion.soft(), label = "deckBottom$k")
            val slot = remember(open == k, summaries[k], ready[k], icons[k], top, bottom) {
                DeckSlot(open == k, summaries[k], ready[k], { toggle(k) }, { RoundedCornerShape(top.value, top.value, bottom.value, bottom.value) }, icons[k])
            }
            Box(Modifier.bringIntoViewRequester(requesters[k])) {
                CompositionLocalProvider(LocalDeckSlot provides slot) { card(k) }
            }
        }
    }
}

/** The mark at the start of a card's title: an icon on a tinted tile, or (older cards) an emoji. */
@Composable
fun CardMark(icon: ImageVector?, emoji: String, size: Dp = 40.dp) {
    val scheme = MaterialTheme.colorScheme
    if (icon != null) {
        Box(
            Modifier
                .size(size)
                .background(scheme.primary.copy(alpha = if (isDarkScheme()) 0.18f else 0.12f), RoundedCornerShape(size * 0.32f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(size * 0.55f), tint = scheme.primary) }
    } else {
        Box(
            Modifier
                .size(36.dp)
                .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.secondaryContainer)), CircleShape),
            contentAlignment = Alignment.Center
        ) { Text(emoji, fontSize = 17.sp) }
    }
}

/**
 * A card with a title row and its content. 3.0.27: the title row spans the card from edge to edge, so
 * a touch lights the card itself, inside its own rounded shape (closed, the whole card); the content
 * opens and closes on one animation ([Motion.expandIn]) with nothing else resizing the card.
 */
@Composable
fun SectionCard(
    title: String,
    emoji: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    collapsible: Boolean = false,
    subtitle: String? = null,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val slot = LocalDeckSlot.current
    var ownOpen by rememberSaveable(title) { mutableStateOf(true) }
    val open = slot?.open ?: ownOpen
    val folds = collapsible || slot != null
    val chevron = animateFloatAsState(if (open) 180f else 0f, Motion.soft(), label = "chevron")
    val round = RoundedCornerShape(24.dp)
    val above = LocalEarly.current
    val ahead = if (folds) remember(above) { Early(above) } else null
    Column(modifier.fillMaxWidth().glassCard(slot?.corners ?: { round }, ahead)) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (folds) Modifier.clickable(onClickLabel = if (open) "طي" else "فتح") {
                        if (slot != null) slot.onToggle() else ownOpen = !ownOpen
                    } else Modifier
                )
                .heightIn(min = if (slot != null) 72.dp else 0.dp)
                .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = if (folds) 14.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CardMark(icon ?: slot?.icon ?: AppIcons.of(emoji), emoji)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Label(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, lines = if (slot != null) 1 else 2)
                val sub = slot?.summary ?: subtitle
                // (what a folded card is set to keeps to its line; what a card is about is said in full)
                // (where the line is short for all of it, what it is set to without the name of its kind, which its icon shows)
                if (sub != null && slot != null) OneOf(listOf(sub, sub.substringAfter(" • ")).distinct(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (sub != null) Hint(sub, maxLines = 2)
            }
            trailing?.invoke()
            val ok = slot?.ok
            if (ok != null) {
                val c by animateColorAsState((if (ok) Good else Amber).ink, Motion.quick(), label = "deckMark")
                Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, Modifier.size(20.dp), tint = c)
                Spacer(Modifier.width(4.dp))
            }
            if (folds) {
                Icon(
                    Icons.Filled.KeyboardArrowDown, null,
                    Modifier.size(28.dp).graphicsLayer { rotationZ = chevron.value }, tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val inside: @Composable () -> Unit = {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = if (folds) 2.dp else 0.dp)) {
                // the cards inside a deck card are cards of their own
                CompositionLocalProvider(LocalDeckSlot provides null) { content() }
            }
        }
        if (ahead != null) Fold(open, ahead, inside) else inside()
    }
}

/**
 * 3.0.55: what a card opens to. It is made before it is asked for, while the app is [Quiet], and kept once made: opened, the card
 * unrolls what is there already, from the frame of the touch on. (Made in that frame, a card's whole content stood before the
 * first step of its opening.) Closed, it takes no room, is not drawn, not touched, and not told of.
 *
 * 3.0.56: made as soon as the first page has come in, before anything that is out of sight; and drawn once by then, unseen
 * ([ahead]). The engine's card has five tiles of colours and a lens of glass that nothing else on the first page has: the first
 * time it was opened after a start the graphics driver made its programs for them in the middle of the movement.
 */
@Composable
private fun Fold(open: Boolean, ahead: Early, content: @Composable () -> Unit) {
    val there = remember { mutableStateOf(open) }
    val fold = remember { Animatable(if (open) 1f else 0f) }
    val focus = LocalFocusManager.current
    val typed = remember { booleanArrayOf(false) }
    LaunchedEffect(open) {
        if (open && !there.value) { there.value = true; withFrameNanos { }; withFrameNanos { } }
        // nothing is typed into a closed card
        if (!open && typed[0]) focus.clearFocus()
        fold.animateTo(if (open) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = 0.0008f))
    }
    LaunchedEffect(Unit) {
        if (there.value) return@LaunchedEffect
        delay(520)
        Quiet.inTurn { if (!there.value) { there.value = true; withFrameNanos { }; withFrameNanos { } } }
        Quiet.ahead { ahead.draw() }
    }
    if (there.value) Box(
        Modifier
            .graphicsLayer { clip = !ahead.now }
            .onFocusChanged { typed[0] = it.hasFocus }
            .layout { m, c ->
                val p = m.measure(c.copy(minHeight = 0))
                val f = fold.value.coerceIn(0f, 1f)
                // closed too it keeps its place, unseen: what it looks like is not drawn up anew each time it opens
                layout(p.width, (p.height * f).roundToInt()) {
                    p.placeRelativeWithLayer(0, 0) { alpha = ((fold.value - 0.06f) / 0.6f).coerceIn(0f, 1f).coerceAtLeast(ahead.light) }
                }
            }
            .then(HiddenElement(!open))
    ) { content() }
}

// ============================================================================ settings list

/** Title above a group of settings rows or cards (Material list subheader, 16 dp inset). */
@Composable
fun GroupTitle(text: String) {
    Text(
        swashTitle(text),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )
}

/** Rows of one settings group on one rounded surface; rows are separated by inset dividers. */
@Composable
fun SettingsGroup(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) GroupTitle(title)
        Column(
            Modifier
                .fillMaxWidth()
                .glassCard(),
            content = content
        )
    }
}

/** Controls of a settings page on one rounded surface with 16 dp padding. */
@Composable
fun SettingsCard(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) GroupTitle(title)
        Column(
            Modifier
                .fillMaxWidth()
                .glassCard()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            content = content
        )
    }
}

/**
 * Two-line list item (72 dp): 40 dp icon tile (3.0.54: the app's own marks), title, what it is set to now, and a chevron that
 * points the way the page opens (left in Arabic).
 */
@Composable
fun SettingsRow(icon: ImageVector, title: String, summary: String, divider: Boolean = true, selected: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) scheme.primaryContainer.copy(alpha = 0.6f) else scheme.primaryContainer.copy(alpha = 0f), Motion.quick(), label = "rowSel")
    // 3.0.55: the row chosen stands on a soft plate of its own inside the card (it was a band from edge to edge)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(20.dp))
            .drawBehind { drawRect(bg) }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CardMark(icon, "")
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Label(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp), tint = scheme.onSurfaceVariant)
    }
    if (divider) {
        HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 1.dp, color = scheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        swashTitle(text),
        modifier = modifier.padding(start = 6.dp, top = 4.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold
    )
}

/** Gradient header that runs under the status bar. */
@Composable
fun AppHeader(statusText: String, statusColor: Color, onSettings: () -> Unit, busy: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(scheme.primaryContainer, scheme.surface)),
                RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
            )
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppMark(52.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("HardSub OCR", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "استخراج الترجمة العربية المدمجة",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                StatusPill(statusText, statusColor, busy)
            }
            FilledTonalIconButton(onClick = onSettings, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.Settings, contentDescription = "الإعدادات")
            }
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color, busy: Boolean = false) {
    val c by animateColorAsState(color.ink, Motion.quick(), label = "pill")
    Row(
        Modifier
            .background(c.copy(alpha = 0.16f), RoundedCornerShape(50))
            .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .animateContentSize(Motion.soft()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).background(c, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, color = c, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Big selectable tile (engine / source choice). [ringed]: the tile sits in a [LiquidTiles] grid, whose
 * lens draws the selected ring, so the tile draws only its own surface.
 */
@Composable
fun SelectTile(
    emoji: String,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    badge: String? = null,
    ringed: Boolean = false,
    icon: ImageVector? = null,
    mark: Pair<Color, Color>? = null,
    /** 3.0.57: the titles, and the words under them, of the tiles it stands among: written at one size. */
    titles: LabelSet? = null,
    subtitles: LabelSet? = null,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val src = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        if (selected) scheme.primaryContainer.copy(alpha = if (ringed) 0.42f else 0.55f) else scheme.surfaceContainerHigh, Motion.quick(), label = "tileBg"
    )
    val edge by animateColorAsState(
        if (selected && !ringed) scheme.primary else scheme.outlineVariant.copy(alpha = 0.5f), Motion.quick(), label = "tileEdge"
    )
    val edgeW by animateDpAsState(if (selected && !ringed) 2.dp else 1.dp, Motion.quick(), label = "tileEdgeW")
    Column(
        modifier
            .pressScale(src)
            .background(bg, shape)
            .border(edgeW, edge, shape)
            .clip(shape)
            .selectable(selected = selected, interactionSource = src, indication = LocalIndication.current, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null && mark != null) {
            // its own tile, lit from above, the glyph in white; a little larger when chosen
            val lift by animateFloatAsState(if (selected) 1f else 0f, Motion.soft(), label = "tileMark")
            Box(
                Modifier
                    .padding(2.dp)
                    .size(42.dp)
                    .graphicsLayer { val k = 1f + 0.06f * lift; scaleX = k; scaleY = k }
                    .shadow((2 + 4 * lift).dp, RoundedCornerShape(13.dp), ambientColor = mark.second, spotColor = mark.second)
                    .background(Brush.verticalGradient(listOf(mark.first, mark.second)), RoundedCornerShape(13.dp))
                    .border(0.75.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f))), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, Modifier.size(25.dp), tint = Color.White) }
        } else if (icon != null) {
            val tint by animateColorAsState(if (selected) scheme.primary else scheme.onSurfaceVariant, Motion.quick(), label = "tileIcon")
            Icon(icon, null, Modifier.padding(4.dp).size(28.dp), tint = tint)
        } else Text(emoji, fontSize = 26.sp, modifier = Modifier.padding(4.dp))
        Spacer(Modifier.height(4.dp))
        Label(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (selected) scheme.onPrimaryContainer else scheme.onSurface, align = TextAlign.Center, among = titles)
        Label(subtitle, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, align = TextAlign.Center, lines = 2, among = subtitles, tail = false)
        if (badge != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                badge,
                modifier = Modifier
                    .background(Amber.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                color = Amber.ink, fontSize = 10.sp, fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun CheckLine(text: String, color: Color = Good) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.CheckCircle, null, tint = color.ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 3.0.51: a point about how something works: its name, and what it does in a sentence. */
@Composable
fun PointLine(title: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Box(Modifier.padding(top = 8.dp).size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(swashTitle(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Hint(text)
        }
    }
}

/** Counter tile. 3.0.55: its figures change in place, all of one width: during a job they change several times a second, and a slide for each was never still. */
@Composable
fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Label(value, color = color, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontFeatureSettings = "tnum"), tail = false)
        Label(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Big determinate ring with the percentage in the middle. The value glides between the job's
 * updates (published every 300 ms) instead of jumping.
 */
@Composable
fun ProgressRing(fraction: Float, label: String, modifier: Modifier = Modifier, size: Dp = 118.dp) {
    val glide = animateFloatAsState(fraction.coerceIn(0f, 1f), tween(320, easing = LinearEasing), label = "ring")
    // the ring glides as it is drawn; the figure is written again only when it reads otherwise
    val percent by remember { androidx.compose.runtime.derivedStateOf { String.format(java.util.Locale.US, "%.1f%%", glide.value * 100) } }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { glide.value },
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = if (size < 110.dp) 9.dp else 11.dp,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(percent, style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (size < 110.dp) 20.sp else 24.sp, fontFeatureSettings = "tnum"))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Labelled thin progress bar (video analysis, reading) with the same gliding value. */
@Composable
fun ProgressLine(title: String, detail: String, fraction: Float, color: Color) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(320, easing = LinearEasing), label = "bar")
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        // each on one line, and beside one another where there is room for both: neither is cut short for the other
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
            Label(title, Modifier.align(Alignment.CenterVertically).padding(end = 10.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.CenterVertically))
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { f },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round
        )
    }
}

/** 3.0.54: a button's words after the app's own mark (an emoji stood there, each phone's own drawing of it). */
@Composable
internal fun IconText(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Label(text)
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun PathChip(text: String, modifier: Modifier = Modifier, empty: Boolean = false) {
    Text(
        text,
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        color = if (empty) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * The element reaches [by] past both sides of the space it is given, its content staying where it
 * was: a row's touch glow can then round past its text into the card's margin.
 */
fun Modifier.bleed(by: Dp): Modifier = this.layout { m, c ->
    if (!c.hasBoundedWidth) {
        val pl = m.measure(c)
        return@layout layout(pl.width, pl.height) { pl.place(0, 0) }
    }
    val p = by.roundToPx()
    val w = c.maxWidth + 2 * p
    val pl = m.measure(c.copy(minWidth = w, maxWidth = w))
    layout(c.maxWidth, pl.height) { pl.place(-p, 0) }
}

/** 3.0.27: a touch lights the whole row as a rounded slab reaching into the card's margin. */
@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .bleed(10.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(swashTitle(title), style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Hint(subtitle)
        }
        Spacer(Modifier.width(10.dp))
        LiquidSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
fun SliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit,
    onDone: (() -> Unit)? = null,
    startLabel: String? = null,
    endLabel: String? = null
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(swashTitle(title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        LiquidSlider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onDone
        )
        if (startLabel != null || endLabel != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text(startLabel ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(endLabel ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun CenterNote(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
fun RowSpaced(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/**
 * Outcome of a test (key, GPU…): green for success, red for failure. It can be hidden («إخفاء») and
 * shown again («إظهار النتيجة») for as long as it stands; a new result shows itself.
 */
@Composable
fun ResultLine(text: String?, ok: Boolean) {
    var hidden by rememberSaveable(text) { mutableStateOf(false) }
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
        exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
    ) {
        val c = if (ok) Good.ink else MaterialTheme.colorScheme.error
        AnimatedContent(
            targetState = hidden,
            transitionSpec = { (fadeIn(tween(Motion.NORMAL, delayMillis = 60)) togetherWith fadeOut(tween(Motion.FAST))).using(SizeTransform(clip = false)) },
            label = "resultHidden"
        ) { isHidden ->
            if (isHidden) {
                TextButton(onClick = { hidden = false }, modifier = Modifier.padding(top = 2.dp)) {
                    Box(Modifier.size(8.dp).background(c, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Label("إظهار النتيجة", style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp))
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .background(c.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text ?: "",
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                        color = c,
                        style = MaterialTheme.typography.bodySmall
                    )
                    IconButton(onClick = { hidden = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Close, "إخفاء النتيجة", Modifier.size(16.dp), tint = c)
                    }
                }
            }
        }
    }
}

// ============================================================================ choices

/**
 * Segmented control (equal-width cells, labels never clipped, 2 lines max). The chosen cell is marked
 * by the liquid lens: it slides between cells, and can be dragged across them.
 */
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    /** Among the parts of one thing rather than on a page of its own: lower, its words smaller. */
    small: Boolean = false,
    onSelect: (T) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val index = options.indexOfFirst { it.first == selected }
    val size = if (small) 11.5.sp else 12.5.sp
    val labels = rememberLabels(options.map { it.second }, size, FontWeight.Bold)
    val currentOptions by rememberUpdatedState(options)
    val currentOnSelect by rememberUpdatedState(onSelect)
    LiquidSelector(
        selected = index,
        onSelect = { i -> currentOptions.getOrNull(i)?.let { currentOnSelect(it.first) } },
        rest = remember(scheme.primary) { LensRest.fill(scheme.primary) },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        axis = LensAxis.Horizontal,
        corner = if (small) 10.5.dp else 12.dp,
        growX = 0.05f,
        growY = 0.22f,
        background = Modifier.background(scheme.surfaceContainerHighest, RoundedCornerShape(if (small) 13.dp else 16.dp))
    ) {
        val g = glass
        val room = if (small) 2.5.dp else 4.dp
        Row(
            Modifier.fillMaxWidth().padding(room),
            horizontalArrangement = Arrangement.spacedBy(room)
        ) {
            options.forEachIndexed { i, (value, label) ->
                val on = i == index
                val sel by animateFloatAsState(if (on) 1f else 0f, Motion.quick(), label = "seg")
                val fg = lerp(scheme.onSurfaceVariant, lerp(scheme.onPrimary, scheme.onSurface, g), sel)
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = if (small) 29.dp else 40.dp)
                        .liquidItem(i)
                        .selectable(selected = on, interactionSource = null, indication = null, enabled = enabled, role = Role.RadioButton) { onSelect(value) }
                        .padding(horizontal = if (small) 2.dp else 4.dp, vertical = if (small) 3.dp else 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // 3.0.57: each with its tail, all of one size, none cut or broken inside a word
                    Label(label, color = fg, fontSize = size, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, align = TextAlign.Center, lines = if (small) 1 else 2, among = labels)
                }
            }
        }
    }
}

data class ChoiceItem<T>(val value: T, val title: String, val subtitle: String? = null)

/**
 * Vertical list of options (settings, where labels are long). The chosen row is marked by the liquid
 * lens; holding a row picks the lens up, and it can be slid to another row.
 */
@Composable
fun <T> ChoiceList(items: List<ChoiceItem<T>>, selected: T, enabled: Boolean = true, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val index = items.indexOfFirst { it.value == selected }
    val currentItems by rememberUpdatedState(items)
    val currentOnSelect by rememberUpdatedState(onSelect)
    LiquidSelector(
        selected = index,
        onSelect = { i -> currentItems.getOrNull(i)?.let { currentOnSelect(it.value) } },
        rest = remember(scheme.primaryContainer) { LensRest.fill(scheme.primaryContainer.copy(alpha = 0.45f)) },
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        axis = LensAxis.Vertical,
        holdToDrag = true,
        corner = 14.dp,
        growX = 0.02f,
        growY = 0.06f
    ) {
        Column(Modifier.fillMaxWidth()) {
            items.forEachIndexed { i, it ->
                val on = i == index
                Row(
                    Modifier
                        .fillMaxWidth()
                        .liquidItem(i)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(
                            selected = on, interactionSource = null, indication = LocalIndication.current,
                            enabled = enabled, role = Role.RadioButton
                        ) { onSelect(it.value) }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = on, onClick = null, enabled = enabled, modifier = Modifier.padding(12.dp))
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(swashTitle(it.title), style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        it.subtitle?.let { sub -> Hint(sub) }
                    }
                }
            }
        }
    }
}

/** One choice of a [LiquidTiles] grid. */
/** [mark]: 3.0.29 — the icon on a tile of its own colours (top to bottom), as an app's icon is. */
class TileSpec(val emoji: String, val title: String, val subtitle: String, val badge: String? = null, val icon: ImageVector? = null, val mark: Pair<Color, Color>? = null)

/**
 * Big choice tiles (engine, source) in a grid. The chosen tile is ringed by the liquid lens, which
 * flows from tile to tile; holding a tile picks it up, and it can be slid to another tile.
 */
@Composable
fun LiquidTiles(
    tiles: List<TileSpec>,
    selected: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    /** 3.0.46: a last row with fewer tiles spreads them over the whole row (five engines in two columns). */
    spanLast: Boolean = false,
    onSelect: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val titles = rememberLabels(tiles.map { it.title }, 14.sp, FontWeight.Bold)
    val subtitles = rememberLabels(tiles.map { it.subtitle }, MaterialTheme.typography.labelSmall, tail = false)
    val currentOnSelect by rememberUpdatedState(onSelect)
    LiquidSelector(
        selected = selected,
        onSelect = { currentOnSelect(it) },
        rest = remember(scheme.primary) { LensRest.ring(scheme.primary) },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        axis = LensAxis.Both,
        holdToDrag = true,
        corner = 20.dp,
        growX = 0.05f,
        growY = 0.06f
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val rows = tiles.chunked(columns)
            rows.forEachIndexed { row, chunk ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chunk.forEachIndexed { col, t ->
                        val i = row * columns + col
                        SelectTile(
                            t.emoji, t.title, t.subtitle, i == selected, enabled,
                            Modifier.weight(1f).fillMaxHeight().liquidItem(i), badge = t.badge, ringed = true, icon = t.icon, mark = t.mark,
                            titles = titles, subtitles = subtitles
                        ) { onSelect(i) }
                    }
                    if (!spanLast || row != rows.lastIndex) repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ============================================================================ error details

/** Expandable technical details with a copy button (for error reports). */
@Composable
fun ErrorDetails(details: String, startExpanded: Boolean = false) {
    val clipboard = LocalClipboardManager.current
    var open by remember { mutableStateOf(startExpanded) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { open = !open }) { Text(if (open) "▲ إخفاء التفاصيل التقنية" else "▼ عرض التفاصيل التقنية") }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { clipboard.setText(AnnotatedString(details)) }) { IconText(AppIcons.Copy, "نسخ التقرير") }
    }
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(Motion.quick()) + expandVertically(Motion.size),
        exit = fadeOut(tween(Motion.FAST)) + shrinkVertically(Motion.size)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .background(Color(0xFF07100F), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            // Stack traces are English: lay them out left-to-right inside the RTL app.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                SelectionContainer {
                    Text(details, fontSize = 10.5.sp, color = Color(0xFFFFB4AB))
                }
            }
        }
    }
}
