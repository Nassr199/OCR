package com.abdulrahman.hardsubocr.ui

import androidx.compose.ui.draw.drawWithContent
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 3.0.29: what the editor's player shares between its parts: whether the full screen shows its controls, and where the
 * picture's place is laid out. 3.0.56: where its time lies, and the sign of a touch on the picture.
 * The picture itself is one view for the editor's whole life ([VideoLayer]): going full screen and back
 * moves it — it is never made again, so mpv never changes surface (which stalled it on the emulator).
 */
@Stable
class EditorPlayerUi {
    var controls by mutableStateOf(true)
    /** True while the Liquid Glass speed selector overlay is open (keeps fullscreen controls visible). */
    var speedOpen by mutableStateOf(false)
    /** The editor's box and the picture's place in it, in root coordinates. */
    var origin by mutableStateOf(Offset.Zero)
    var spot by mutableStateOf<Rect?>(null)
    /** 3.0.64: the picture's place on HYDRA's page, in that page; whether the picture is laid out there; what of that page is the picture's own under it. */
    internal var stage by mutableStateOf<Rect?>(null)
    internal var onStage by mutableStateOf(false)
    internal var stageDeck: androidx.compose.ui.layout.LayoutCoordinates? = null
    /** Where what lies over both pages begins, in root coordinates; and where the picture is. */
    internal var above by mutableStateOf(Offset.Zero)
    internal val lies: Rect? get() = if (onStage) stage?.translate(above) else spot
    /** The time's place in the deck that is shown. */
    internal val place = TimePlace()
    /** What a touch on the picture did. */
    internal var sign by mutableStateOf<Sign?>(null)
    /** The film's own view: what it shows now can be taken from it. */
    internal var view: android.view.TextureView? = null
    /** What the film shows now, no wider than 1280 points; null: no film. */
    internal fun still(): android.graphics.Bitmap? = stillForTest ?: view?.takeIf { it.isAvailable && it.width > 0 }?.let { v -> val w = v.width.coerceAtMost(1280); runCatching { v.getBitmap(w, (w.toLong() * v.height / v.width).toInt().coerceAtLeast(1)) }.getOrNull() }
    internal companion object {
        /** Tests only: the film's picture, where no player draws one; and where on the screen it is. */
        var stillForTest: android.graphics.Bitmap? = null
        var placeForTest: Rect? = null
    }
    /** How much of the whole screen the controls cover from its bottom (px): the subtitle stands above them. */
    internal var covered by mutableFloatStateOf(0f)
}

/**
 * 3.0.28: the video in the editor (Subtitle Edit's video player, on mpv). 3.0.29: the place the picture
 * takes (drawn there by [VideoLayer]), the seek bar that moves the picture with the finger and carries
 * the lines as marks, the transport and the whole screen; with a line open, «set start», «set end» at
 * the video's place and «play line».
 *
 * 3.0.42: space-efficient authentic Liquid Glass studio console across portrait, landscape split-pane,
 * tablet, and fullscreen. In landscape split-pane ([fill] = true), the cue strip reserves a constant
 * slim slot so opening or closing a subtitle line NEVER shrinks the video or flashes a black edge.
 */
@Composable
fun VideoPane(
    vm: MainViewModel,
    slot: PlayerSlot,
    hand: TimeHand,
    ui: EditorPlayerUi,
    modifier: Modifier = Modifier,
    videoModifier: Modifier = Modifier,
    compact: Boolean = false,
    fill: Boolean = false,
    controls: Boolean = true
) {
    val player = slot.player
    Box(modifier) {
        Column(if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
            // [fill]: the picture takes the height the controls leave (beside the lines on a phone on its side)
            VideoSpot(slot, ui, Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier).then(videoModifier))
            if (player != null) AnimatedVisibility(controls, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(20.dp))
                        .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 4.dp)
                ) {
                    PlayerDeck(
                        vm = vm,
                        player = player,
                        hand = hand,
                        ui = ui,
                        compact = compact,
                        light = false,
                        keepsLine = fill
                    )
                }
            }
        }
        if (player != null && controls) FewSeconds(hand, ui.place, compact) { a, b -> linesOnStrip(vm.editor, a, b) }
    }
}

/** The subtitle's lines from [from] to [to] (µs), as the open strip shows them. */
private fun linesOnStrip(ed: SubtitleEditor, from: Long, to: Long): List<LineOnStrip> {
    val now = ed.showing
    val open = ed.selected
    return ed.within(from / 1000, to / 1000 + 1).mapNotNull { i ->
        val e = ed.cues.getOrNull(i)?.e ?: return@mapNotNull null
        LineOnStrip(e.startMs * 1000, e.endMs * 1000, plainWords(e.text), i in now, i == open)
    }
}

private val TAGS = Regex("\\{\\\\[^}]*\\}|</?[^>]{1,24}>")
/** A line's words without their marks, on one line. */
internal fun plainWords(text: String): String = text.replace(TAGS, "").replace("\\N", " ").replace('\n', ' ').replace("\r", "").trim()

/**
 * Shared optical Liquid Glass surface for inner deck controls (clear frosted glass or primary tinted
 * glass with luminous crown sheen, internal caustic, Glisse specular bezel, and live radial touch light).
 */
@Composable
internal fun Modifier.liquidDeckSurface(
    shape: Shape,
    light: Boolean,
    tinted: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.primary,
    touch: GlassTouch? = null
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val topFill = when {
        tinted -> lerp(tint, Color.White, 0.12f)
        light -> Color.White.copy(alpha = 0.17f)
        dark -> scheme.surfaceContainerHighest.copy(alpha = 0.54f)
        else -> Color.White.copy(alpha = 0.82f)
    }
    val botFill = when {
        tinted -> lerp(tint, Color.Black, 0.14f)
        light -> Color.White.copy(alpha = 0.08f)
        dark -> scheme.surfaceContainerHigh.copy(alpha = 0.34f)
        else -> Color(0xFFEDF1F7).copy(alpha = 0.64f)
    }
    val crownSheen = Color.White.copy(alpha = when {
        tinted -> 0.22f
        light -> 0.18f
        dark -> 0.09f
        else -> 0.56f
    })
    val caustic = Color.White.copy(alpha = when {
        tinted -> 0.14f
        light -> 0.08f
        dark -> 0.045f
        else -> 0.26f
    })
    val borderCol = when {
        tinted -> Color.White.copy(alpha = 0.36f)
        light -> Color.White.copy(alpha = 0.24f)
        dark -> Color.White.copy(alpha = 0.17f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val shineHigh = Color.White.copy(alpha = when {
        tinted -> 0.58f
        light -> 0.44f
        dark -> 0.32f
        else -> 0.88f
    })
    val shineLow = Color.White.copy(alpha = if (dark || light) 0.03f else 0.12f)
    val shineEcho = Color.White.copy(alpha = when {
        tinted -> 0.28f
        light -> 0.20f
        dark -> 0.15f
        else -> 0.48f
    })
    return this
        .clip(shape)
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(outline, Brush.verticalGradient(listOf(topFill, botFill), 0f, size.height))
            // Luminous top crown reflection
            drawOutline(outline, Brush.verticalGradient(listOf(crownSheen, Color.Transparent), 0f, size.height * 0.48f))
            // Lower edge internal caustic
            drawOutline(outline, Brush.verticalGradient(listOf(Color.Transparent, caustic), size.height * 0.72f, size.height))
            // Live radial touch light where finger lands
            val tl = if (Appearance.touchLight) touch?.light ?: 0f else 0f
            if (tl > 0.004f) {
                val at = Offset(size.width / 2f, size.height / 2f) + (touch?.at ?: Offset.Zero)
                val r = max(size.width, size.height) * 0.85f
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = (if (dark || light) 0.24f else 0.36f) * tl), Color.Transparent), at, r),
                    r,
                    at
                )
            }
            // Crisp frosted rim + directional Glisse specular highlight
            drawOutline(outline, borderCol, style = Stroke(0.8.dp.toPx()))
            drawOutline(
                outline,
                Brush.linearGradient(listOf(shineHigh, shineLow, shineEcho), Offset.Zero, Offset(size.width, size.height)),
                style = Stroke(1.05.dp.toPx())
            )
        }
}

/** Tracks touch-down anchor for [GlassTouch] press swell + radial light without stealing clicks. */
internal fun Modifier.trackGlassPress(touch: GlassTouch, enabled: Boolean, small: Boolean = true): Modifier =
    this.pointerInput(enabled) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (!enabled) return@awaitEachGesture
            val c = Offset(size.width / 2f, size.height / 2f)
            if (small) touch.buttonDown(down.position - c) else touch.surfaceDown(down.position - c)
            try {
                while (true) {
                    val ch = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                }
            } finally {
                touch.up()
            }
        }
    }

/**
 * The picture's place in the layout: as large as fits at the video's shape; [VideoLayer] draws the picture there.
 * Implemented as a single subcomposition-free [Layout] reporting its fitted bounds on both [onPlaced] and
 * [onGloballyPositioned] so [VideoLayer] tracks [PlayerDeck] height changes on every frame without ever
 * lagging or overlapping the controls deck.
 */
@Composable
internal fun VideoSpot(slot: PlayerSlot, ui: EditorPlayerUi, modifier: Modifier) =
    FilmSpot(slot, modifier, null, { ui.spot }) { ui.spot = it }

/** A place for the picture as large as [modifier] has room for, in the film's own shape: [lies] is told where it is, in the window or, of a page that moves, in [page]. */
@Composable
internal fun FilmSpot(slot: PlayerSlot?, modifier: Modifier, page: (() -> androidx.compose.ui.layout.LayoutCoordinates?)?, was: () -> Rect?, lies: (Rect) -> Unit) {
    val aspect = (slot?.player?.aspect?.takeIf { it > 0f } ?: 16f / 9f).coerceIn(0.3f, 4f)
    // 3.0.56: one and the same for both, and it asks for the shape as it is called. References to a function in here are equal to
    // Compose whatever shape they hold: one of the two went on with the shape taken before the film's own was known, each undid
    // what the other had written, and the whole window was laid out and drawn anew, frame after frame, shown or not, for as long
    // as a film of another shape than 16:9 was in the editor.
    val shape = rememberUpdatedState(aspect)
    val last by rememberUpdatedState(was); val tell by rememberUpdatedState(lies); val of by rememberUpdatedState(page)
    val publish: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = remember { put@{ c ->
        if (!c.isAttached) return@put
        val mw = c.size.width.toFloat()
        val mh = c.size.height.toFloat()
        if (mw <= 0f || mh <= 0f) return@put
        val w: Float
        val h: Float
        if (mw / shape.value > mh) {
            h = mh
            w = (mh * shape.value).coerceAtMost(mw)
        } else {
            w = mw
            h = (mw / shape.value).coerceAtMost(mh)
        }
        val pos = of?.let { p -> p()?.takeIf { it.isAttached }?.localPositionOf(c, Offset.Zero) ?: return@put } ?: c.positionInRoot()
        val left = pos.x + (mw - w) / 2f
        val top = pos.y + (mh - h) / 2f
        val next = Rect(left, top, left + w, top + h)
        val before = last()
        if (before == null || maxOf(abs(before.left - next.left), abs(before.top - next.top), abs(before.right - next.right), abs(before.bottom - next.bottom)) > 0.25f) tell(next)
    } }
    Layout(
        content = {},
        modifier = modifier
            .onPlaced(publish)
            .onGloballyPositioned(publish)
    ) { _, constraints ->
        val mw = constraints.maxWidth
        val mh = if (constraints.hasBoundedHeight) constraints.maxHeight else (mw / aspect).roundToInt()
        val w: Int
        val h: Int
        if (constraints.hasBoundedHeight && mw / aspect > mh) {
            h = mh
            w = (mh * aspect).roundToInt().coerceAtMost(mw)
        } else {
            w = mw
            h = (mw / aspect).roundToInt().coerceAtMost(mh)
        }
        layout(
            width = w.coerceIn(constraints.minWidth, constraints.maxWidth),
            height = h.coerceIn(constraints.minHeight, constraints.maxHeight)
        ) {}
    }
}

/**
 * The editor's picture with the subtitle on it: one view for as long as the editor shows a video, laid
 * over the editor where [VideoSpot] is, or over the whole screen. When [parked] (under a subpage such
 * as Sync or Point Sync), keeps the TextureView surface alive without tearing down mpv.
 *
 * 3.0.56: over the player's picture, the frame under the hand out of memory; a finger that stays on the picture goes over the
 * film frame by frame; a tap plays or stops it, and says so. On the whole screen a tap shows the controls or puts them away, two
 * at a side go five seconds back or on, and the subtitle stands above the controls while they are there.
 *
 * 3.0.64: it is one for the editor's page and for HYDRA's: on the [way] from the one to the other it glides from its place there to its place here,
 * drawn as it is, and is laid out anew (the player's surface is as large as it) once it is there.
 */
@Composable
internal fun VideoLayer(
    vm: MainViewModel, slot: PlayerSlot, hand: TimeHand, look: SubtitleLook, ui: EditorPlayerUi, full: Boolean, parked: Boolean = false,
    /** 3.0.59: the lines of an ASS script, drawn as players draw them. */
    ass: AssScreen? = null, /** What is done to the open line on the picture itself. */ hands: LineHands? = null,
    way: SlideWay? = null, /** On HYDRA's page: a touch on it plays the line that is worked on. */ onTap: (() -> Unit)? = null
) {
    val ed = vm.editor
    val player = slot.player
    LaunchedEffect(ui) { androidx.compose.runtime.snapshotFlow { ui.lies }.collect { EditorPlayerUi.placeForTest = it } }
    if (way != null) LaunchedEffect(way, ui) { androidx.compose.runtime.snapshotFlow { way.away }.collect { a -> if (a <= 0f) ui.onStage = ui.stage != null else if (a >= 1f) ui.onStage = false } }
    // (open to the few seconds, the strip stands over the deck by that much more)
    val more = with(LocalDensity.current) { 26.dp.toPx() }
    val lifted by animateFloatAsState(if (full && ui.controls) ui.covered + (if (hand.fine) more else 0f) else 0f, spring(dampingRatio = 1f, stiffness = 500f), label = "lifted")
    var high by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            // the whole screen is black around the picture
            .then(if (full) Modifier.background(Color.Black) else Modifier)
            .layout { m, c ->
                val r = when {
                    full -> Rect(0f, 0f, c.maxWidth.toFloat(), c.maxHeight.toFloat())
                    else -> {
                        val s = (if (ui.onStage) ui.stage else null) ?: ui.spot?.translate(-ui.origin)
                        if (s != null && s.width >= 1f && s.height >= 1f) s
                        else if (parked) Rect(0f, 0f, 16f, 9f)
                        else Rect.Zero
                    }
                }
                val w = r.width.roundToInt().coerceAtLeast(0)
                val h = r.height.roundToInt().coerceAtLeast(0)
                val p = m.measure(Constraints.fixed(w, h))
                layout(c.maxWidth, c.maxHeight) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
            }
            .onSizeChanged { high = it.height.toFloat() }
            .then(if (way == null || full) Modifier else Modifier.graphicsLayer {
                val a = ui.spot?.translate(-ui.origin); val b = ui.stage
                val from = if (ui.onStage) b else a
                if (a == null || b == null || from == null || from.width < 1f || from.height < 1f) return@graphicsLayer
                val t = (1f - way.away).coerceIn(0f, 1f)
                if (t <= 0f && !ui.onStage || t >= 1f && ui.onStage) return@graphicsLayer
                val now = androidx.compose.ui.geometry.lerp(a, b, t)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = now.width / from.width; scaleY = now.height / from.height
                translationX = now.left - from.left; translationY = now.top - from.top
            }.drawWithContent {
                drawContent()
                // (as dark as the page it goes with, while another covers that)
                val d = way.dims
                if (d > 0f) drawRoundRect(Color.Black.copy(alpha = d), cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()))
            })
    ) {
        VideoBox(slot, Modifier.fillMaxSize(), shape = if (full) RectangleShape else RoundedCornerShape(18.dp), onView = { ui.view = it }) {
            HandPicture(hand)
            // 3.0.51: every line of this moment, each at its place: a second character's at the top ({\an8}); of two at
            // the bottom the later above the earlier, as players stack them
            val script = ass != null && ed.format == com.abdulrahman.hardsubocr.core.SubFormat.ASSA
            val on = if (script) emptyList() else ed.showing.mapNotNull { ed.cues.getOrNull(it)?.e?.text }
            if (script && ass != null) {
                val plays = player?.paused == false; val file = player?.fileSize
                SideEffect { ass.goesOn(plays, hand.frame / 1000); if (file != null) ass.film(file.first, file.second) }
                AssLines(ass, Modifier.matchParentSize().graphicsLayer()) { ed.playheadMs ?: 0L }
            }
            val tapped = {
                if (!parked) {
                    if (onTap != null) { if (player != null && player.loaded) { ui.sign = Sign(if (player.paused) AppIcons.Play else AppIcons.Pause, null, 0); onTap() } }
                    else if (full) ui.controls = !ui.controls
                    else if (player != null && player.loaded) { ui.sign = Sign(if (player.paused) AppIcons.Play else AppIcons.Pause, null, 0); playOrStop(player, hand) }
                }
            }
            SubtitleLayer(
                text = on.filter { Regions.placeOf(it) == Regions.Place.BOTTOM }.reversed().joinToString("\n").ifEmpty { null },
                top = on.filter(Regions::isTop).joinToString("\n").ifEmpty { null },
                middle = on.filter { Regions.placeOf(it) == Regions.Place.MIDDLE }.joinToString("\n").ifEmpty { null },
                look = look,
                editable = player != null && !parked,
                ghost = ed.selected?.let { ed.cues.getOrNull(it)?.e?.text }?.takeIf { it.isNotBlank() } ?: "نص الترجمة يظهر هنا",
                onTap = tapped,
                rtl = ed.rtlMode,
                hand = hand.takeIf { player != null && !parked },
                sides = if (full && player != null) { side -> ui.sign = Sign(if (side < 0) AppIcons.Back5 else AppIcons.On5, null, side); hand.skip(side * 5_000_000L) } else null,
                // the picture may end above the screen's end
                covered = { h -> if (lifted <= 0f) 0f else (lifted - (high - h) / 2f).coerceAtLeast(0f) },
                own = !script
            )
            if (script && ass != null && hands != null && !parked) HandsOnPicture(ass, hands, Modifier.matchParentSize(), tapped, { hands.first?.let { e -> ed.playheadMs?.let { (it - e.startMs).toInt() } } }, plays = if (onTap == null) null else player?.paused == false) { ui.still() }
            if (player != null && !parked) {
                OnItsWay(player, hand)
                SignOnPicture { ui.sign }
                TimeOnPicture(hand, top = if (full) 14.dp else 8.dp) { BesideOnPicture(hand, near = { ed.beside(hand.shown / 1000) }, hint = !vm.s.knowsDepth) }
                DepthOnPicture(hand)
                if (!full) {
                    HeldTold(vm, player, hand)
                    // 3.0.57: the whole screen is the picture's own matter, not the time's: its button is at the picture's corner
                    // (where the way back is on the whole screen), and out of the way while a finger goes over the film
                    // (nor while a colour is taken from the picture: all of it is there to take one from)
                    AnimatedVisibility(player.loaded && !hand.held && !hand.fine && hands?.on != OnPicture.PICK && onTap == null, Modifier.align(Alignment.TopEnd), enter = fadeIn(), exit = fadeOut()) {
                        FilmButton(AppIcons.Fullscreen, "ملء الشاشة", Modifier.padding(5.dp), size = 34.dp, glyph = 19.dp) { ui.controls = true; ed.fullscreen = true }
                    }
                }
            }
        }
    }
}

/**
 * The whole screen's controls, over the picture ([VideoLayer] fills the screen; the phone's bars
 * hidden): a tap on the video shows or hides them, and they leave by themselves while it plays.
 * 3.0.56: a wide film is seen on a phone lying on its side, whichever way the phone is held.
 */
@Composable
fun FullscreenControls(vm: MainViewModel, slot: PlayerSlot, hand: TimeHand, ui: EditorPlayerUi) {
    val ed = vm.editor
    val player = slot.player
    TabBackHandler { ed.fullscreen = false }
    // the phone's own bars leave while the video fills the screen
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val c = window?.let { WindowCompat.getInsetsController(it, view) }
        c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { c?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LiesAsTheFilm(player?.aspect ?: 0f)
    LaunchedEffect(ui.controls, player?.paused, hand.held, hand.fine, ui.speedOpen) {
        if (ui.controls && player?.paused == false && !hand.held && !hand.fine && !ui.speedOpen) {
            delay(3200)
            ui.controls = false
        }
    }
    // a finger that stays on the picture is shown its frames on the strip
    LaunchedEffect(hand.fine) { if (hand.fine) ui.controls = true }
    Box(Modifier.fillMaxSize()) {
        // Bottom cinema scrim + dark Liquid Glass studio deck
        AnimatedVisibility(ui.controls && player != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            val p = player ?: return@AnimatedVisibility
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 10.dp)
                    // (from the deck's top to the screen's end)
                    .onPlaced { c -> c.parentLayoutCoordinates?.let { ui.covered = c.size.height + (it.size.height - c.size.height - c.positionInParent().y) } },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 820.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .drawBehind {
                            val shape = RoundedCornerShape(24.dp)
                            val outline = shape.createOutline(size, layoutDirection, this)
                            drawOutline(outline, Brush.verticalGradient(listOf(Color(0xA614171D), Color(0xBD0A0C10)), 0f, size.height))
                            drawOutline(outline, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent), 0f, size.height * 0.42f))
                            drawOutline(
                                outline,
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.22f)), Offset.Zero, Offset(size.width, size.height)),
                                style = Stroke(1.1.dp.toPx())
                            )
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(onSurface = Color.White)) {
                        PlayerDeck(vm, p, hand, ui, compact = false, light = true)
                    }
                }
            }
        }
        // Top Liquid Glass exit button & video title pill (while the picture goes frame by frame, its time stands there)
        AnimatedVisibility(ui.controls && !hand.fine, Modifier.align(Alignment.TopStart), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilmButton(AppIcons.FullscreenExit, "خروج من ملء الشاشة", size = 44.dp, glyph = 21.dp) { ed.fullscreen = false }
                if (!ed.videoName.isNullOrBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        Words.file(ed.videoName.orEmpty()),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.44f))
                            .liquidDeckSurface(RoundedCornerShape(50), light = true)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
        if (player != null && ui.controls) FewSeconds(hand, ui.place, tight = false) { a, b -> linesOnStrip(ed, a, b) }
    }
}

/** A round button of dark glass on the picture itself. */
@Composable
private fun FilmButton(icon: ImageVector, name: String, modifier: Modifier = Modifier, size: Dp, glyph: Dp, onClick: () -> Unit) {
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    Box(
        modifier
            .size(size)
            .graphicsLayer { val s = 1f + 0.08f * touch.press; scaleX = s; scaleY = s }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.46f))
            .liquidDeckSurface(CircleShape, light = true, touch = touch)
            .trackGlassPress(touch, enabled = true, small = true)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, name, Modifier.size(glyph), tint = Color.White) }
}

/** While the film fills a phone's screen, the screen lies as the film does; after it, as it did before. A tablet stays as it is held. */
@Composable
private fun LiesAsTheFilm(aspect: Float) {
    val act = LocalView.current.context as? Activity ?: return
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val lies = when { !phone || aspect <= 0f -> 0; aspect > 1.2f -> 1; aspect < 0.84f -> 2; else -> 0 }
    DisposableEffect(act, lies) {
        val was = act.requestedOrientation
        if (lies != 0) act.requestedOrientation =
            if (lies == 1) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
        onDispose { if (lies != 0) act.requestedOrientation = was }
    }
}

/** A draggable bar between two panes: [onDrag] gets the finger's movement in px along [vertical] (true: up and down). */
@Composable
fun SplitHandle(vertical: Boolean, onDrag: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, thickness: Dp = 22.dp) {
    val scheme = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var active by remember { mutableStateOf(false) }
    val drag by androidx.compose.runtime.rememberUpdatedState(onDrag)
    val done by androidx.compose.runtime.rememberUpdatedState(onDone)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .then(if (vertical) Modifier.fillMaxWidth().height(thickness) else Modifier.width(thickness).fillMaxHeight())
            .pointerInputDrag(vertical, rtl, onStart = { active = true; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) },
                onDrag = { drag(it) }, onEnd = { active = false; done() }),
        contentAlignment = Alignment.Center
    ) {
        val c = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.45f)
        Box(
            Modifier
                .then(if (vertical) Modifier.size(width = if (active) 56.dp else 40.dp, height = 5.dp) else Modifier.size(width = 5.dp, height = if (active) 56.dp else 40.dp))
                .background(c, RoundedCornerShape(50))
        )
    }
}

private fun Modifier.pointerInputDrag(vertical: Boolean, rtl: Boolean, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(vertical, rtl) {
            detectDragGestures(
                onDragStart = { onStart() },
                onDragEnd = { onEnd() },
                onDragCancel = { onEnd() }
            ) { change, amount ->
                change.consume()
                onDrag(if (vertical) amount.y else if (rtl) -amount.x else amount.x)
            }
        }
    )
