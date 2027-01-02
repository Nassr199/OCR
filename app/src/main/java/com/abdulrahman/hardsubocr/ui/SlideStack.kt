package com.abdulrahman.hardsubocr.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * 3.0.55: while a page moves it is one picture, drawn once into a layer of its own and then only moved: its text, its glass and its
 * soft edges were drawn anew by the graphics chip at every step of the way, for a page on which nothing changes. At rest it is
 * drawn directly again.
 */
internal fun GraphicsLayerScope.onePicture(moving: Boolean) {
    compositingStrategy = if (moving) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}

/**
 * 3.0.56: what is being written in is let go of in the turn its page begins to leave ([shown] is another one). The mark under a
 * cursor, by which it is moved, stands in a window of its own over the whole screen; a page is kept once made, and a field in it
 * kept the cursor: the mark stayed where it was over whatever came next.
 */
@Composable
internal fun WritingEnds(shown: Any?) {
    val focus = LocalFocusManager.current
    DisposableEffect(shown) { onDispose { focus.clearFocus(force = true) } }
}

/**
 * 3.0.56: and with the keyboard put away: the cursor goes with it, and its mark, instead of standing on the page with nothing to
 * write by. Not while another window has the screen (a keyboard chosen from the phone's list comes back to the same field).
 */
@Composable
internal fun WritingEndsWithTheKeyboard() {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val window = LocalWindowInfo.current
    LaunchedEffect(ime, density) {
        var was = false
        snapshotFlow { ime.getBottom(density) > 0 }.collectLatest { up ->
            if (was && !up) {
                // put away for another (the phone was turned, say), it is back in a moment
                delay(160)
                if (window.isWindowFocused) focus.clearFocus()
            }
            was = up
        }
    }
}

/**
 * 3.0.64: how far the page of a [SlideStack] is from its place, for what lies over the stack ([SlideStack]'s «over»): [away] 0, it stands there; 1,
 * it is away. [dims]: how dark the page under is by now, where that is the one it goes with. Read as things are drawn.
 */
@Stable
class SlideWay internal constructor(private val at: () -> Float, private val dark: () -> Float) {
    val away: Float get() = at()
    val dims: Float get() = dark()
}

/** Material 3's emphasized deceleration: what comes in arrives fast and settles slowly. */
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/**
 * 3.0.31: a page opened over another, as Telegram and iOS move them. The page slides in from the
 * side the reading goes on to (the left in Arabic) and covers the one it came from; that one moves a
 * quarter of the way along with it (parallax) and dims. Back, the page goes the way it came.
 *
 * Back follows the hand all the way: the system's back gesture (Android 14 and on, from either edge)
 * and a swipe anywhere on the page toward the side it came from ([swipe]; not where something in the
 * page takes the swipe itself, a slider say) move the page with the finger, the page under it showing
 * as it goes; let go past a third of the way, or quickly, it goes; otherwise it comes back.
 * The page under stays as it was (its scroll, its state): it is never left.
 *
 * 3.0.55: the pages of [ahead] are made before they are asked for, hidden, one at a time while nothing else goes on ([Quiet]),
 * and kept once made: a page asked for is there, and its way in begins with the touch. (Made in the frame it was asked for,
 * the whole of a page stood before the first step of its motion: the drop he saw at the first touch.)
 */
@Composable
fun <T : Any> SlideStack(
    page: T?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    swipe: Boolean = true,
    ahead: List<T> = emptyList(),
    /**
     * 3.0.64: what lies over the page under and goes with it, as if it were on it; over a page that takes it ([taken]: the film of the editor, which has
     * one view for both) it lies above that one as well, and goes its own way from its place in the one to its place in the other.
     */
    over: (@Composable (SlideWay) -> Unit)? = null, taken: (T) -> Boolean = { false },
    base: @Composable () -> Unit,
    content: @Composable (T) -> Unit
) {
    val back by rememberUpdatedState(onBack)
    val scope = rememberCoroutineScope()
    // 0: the page in its place; 1: away at the side it comes from
    val away = remember { Animatable(1f) }
    var shown by remember { mutableStateOf(page) }
    // the speed a hand let go with (in pages a second), for the page's way out
    var flung by remember { mutableStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    val stands = remember { derivedStateOf { shown != null && away.value == 0f && !away.isRunning } }
    val moving = remember { derivedStateOf { shown != null && (away.isRunning || away.value > 0f && away.value < 1f) } }
    val made = remember { mutableStateListOf<T>() }
    shown?.let { if (it !in made) made.add(it) }
    MadeAhead(ahead, made)
    // a page no longer to be had is not kept
    LaunchedEffect(ahead) { made.removeAll { it !in ahead && it != shown } }
    WritingEnds(page)
    // and as a hand begins to draw it back
    WritingEnds(held)
    val under = rememberEarly()

    LaunchedEffect(page) {
        if (page != null) {
            val fresh = shown == null || shown != page
            val there = page in made
            if (fresh) away.snapTo(1f)
            shown = page
            // not made yet: it is made first, in a frame of its own, and only then does it move
            if (!there) { withFrameNanos { }; withFrameNanos { } }
            away.animateTo(0f, tween(420, easing = EmphasizedDecelerate))
        } else if (shown != null) {
            val v = flung
            flung = 0f
            away.animateTo(1f, spring(dampingRatio = 1f, stiffness = 420f), initialVelocity = v)
            val gone = shown
            shown = null
            if (gone !in ahead) made.remove(gone)
        }
    }

    // the system's back gesture moves the page with the finger (not while the tab is kept hidden)
    StackBack(page != null, onHeld = { held = it }, onProgress = { away.snapTo(it) }, onBack = { back() }) {
        scope.launch { away.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 500f)) }
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // the side the page comes from: +1 the right (left-to-right reading), -1 the left (Arabic)
    val from = if (rtl) -1f else 1f
    val dark = isDarkScheme()
    val shadow = with(LocalDensity.current) { 18.dp.toPx() }
    // what is open on the page under, above both in the window: it goes with its page (3.0.58)
    val lower = remember(from) { UnderPage(from, { away.value }) { stands.value } }

    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { if (it.isAttached) it.boundsInRoot().let { b -> if (b != lower.at) lower.at = b } }) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val drag = rememberDraggableState { delta ->
            // toward the side the page came from: away; the other way: back in place, no further
            scope.launch { away.snapTo((away.value + delta * from / width).coerceIn(0f, 1f)) }
        }
        // the page under: a quarter along with the page, dimmed under it; not drawn while covered
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = if (shown == null) 0f else 1f - away.value
                    translationX = -from * UNDER_SHIFT * width * p
                    alpha = if (shown != null && away.value == 0f && !held) 0f else 1f
                }
                .drawWithContent {
                    drawContent()
                    val p = if (shown == null) 0f else 1f - away.value
                    if (p > 0f) drawRect(Color.Black.copy(alpha = underDims(dark) * p))
                }
                .graphicsLayer { onePicture(moving.value || under.now) }
                // one chain of modifiers, covered or not (see KeepTabs): nothing under the page is drawn anew as it comes
                .then(HiddenElement(shown != null))
        ) {
            // covered, the page under is not the one shown (its back, its bar folding stay out of it)
            CompositionLocalProvider(LocalEarly provides under, LocalUnderPage provides lower) { Covered(shown != null, page == null, lower, base) }
        }

        if (over != null) {
            val own = shown.let { it != null && taken(it) }
            val mine by rememberUpdatedState(own)
            val dim by rememberUpdatedState(underDims(dark))
            val way = remember { SlideWay({ if (mine) away.value else 1f }) { if (mine || shown == null) 0f else dim * (1f - away.value) } }
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(if (own) 2f else 0.5f)
                    .graphicsLayer {
                        val p = if (shown == null || own) 0f else 1f - away.value
                        translationX = -from * UNDER_SHIFT * width * p
                        alpha = if (shown != null && !own && away.value == 0f && !held) 0f else 1f
                    }
                    .then(UnsaidElement(shown != null && !own))
            ) {
                CompositionLocalProvider(LocalEarly provides under, LocalUnderPage provides lower, LocalTabShown provides (LocalTabShown.current && (shown == null || own))) { over(way) }
            }
        }

        for (p in made.toList()) key(p) {
            val here = p == shown
            val early = rememberEarly()
            Box(
                Modifier
                    .fillMaxSize()
                    // made and not shown, it lies under everything and draws nothing
                    .zIndex(if (here) 1f else -1f)
                    .graphicsLayer {
                        translationX = if (here) from * width * away.value else if (early.now) 0.4f else 0f
                        alpha = if (here) 1f else early.light
                    }
                    // its edge over the page under casts a soft shadow
                    .drawBehind {
                        val a = if (here) 0.22f * (1f - away.value) * (if (away.value > 0f) 1f else 0f) else 0f
                        if (a > 0f) {
                            val x0 = if (from > 0) -shadow else size.width
                            drawRect(
                                Brush.horizontalGradient(
                                    if (from > 0) listOf(Color.Transparent, Color.Black.copy(alpha = a)) else listOf(Color.Black.copy(alpha = a), Color.Transparent),
                                    x0, x0 + shadow
                                ),
                                Offset(x0, 0f), Size(shadow, size.height)
                            )
                        }
                    }
                    .then(HiddenElement(!here))
                    // what the page does not take itself never reaches the page under it
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                    .then(
                        if (swipe) Modifier.draggable(
                            drag,
                            Orientation.Horizontal,
                            enabled = page != null && here,
                            onDragStarted = { held = true },
                            onDragStopped = { velocity ->
                                held = false
                                val v = velocity * from / width
                                if (away.value > 0.33f || v > 1.1f) {
                                    flung = v.coerceAtLeast(0f)
                                    back()
                                } else {
                                    away.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 500f), initialVelocity = v)
                                }
                            }
                        ) else Modifier
                    )
            ) {
                // 3.0.32: the page's own background drawn inside the page only. Its glows (circles far
                // larger than the screen) were drawn past its edges too: on its way out they lit the
                // page under it, which then went dark at once when the page was gone.
                Box(Modifier.fillMaxSize().graphicsLayer { clip = true; onePicture(here && moving.value || early.now) }) {
                    AppBackground()
                    CompositionLocalProvider(LocalTabShown provides (LocalTabShown.current && here), LocalPageOpen provides here, LocalPageStands provides stands, LocalEarly provides early, LocalUnderPage provides null) { content(p) }
                }
            }
        }
    }
}

/**
 * 3.0.55: pages made before they are asked for ([made] takes them), one at a time, each when the app has been [Quiet] for a
 * while: no finger on the screen, nothing it set going still moving.
 */
@Composable
private fun <T : Any> MadeAhead(ahead: List<T>, made: MutableList<T>) {
    if (ahead.isEmpty()) return
    LaunchedEffect(Unit) {
        delay(1_500)
        for (p in ahead) if (p !in made) {
            Quiet.wait()
            if (p !in made) made.add(p)
            withFrameNanos { }
            delay(120)
        }
    }
}

/**
 * 3.0.55: what is made ahead is drawn once as well, while nothing else goes on, and nobody sees it: a 255th of it, with what it
 * lies in, under what is shown; and what is shown is drawn once as it is when it moves, one picture. The graphics driver makes a
 * program for every kind of thing the first time it is drawn, and another one for it in a picture of its own, and that takes a
 * frame or several: thrown away with every update of the app, all of them were made again in the middle of the first movements
 * after one (thirteen in the first change of tab). Made here, they are there by the first touch.
 */
class Early(private val above: Early?) {
    private var on by androidx.compose.runtime.mutableIntStateOf(0)
    /** It is being drawn now; read while drawing. */
    val now: Boolean get() = on > 0
    /** The light an unseen thing is drawn in. */
    val light: Float get() = if (on > 0) 1f / 255f else 0f
    private fun lit(more: Int) { on += more; above?.lit(more) }
    suspend fun draw() = Quiet.inTurn {
        withFrameNanos { }
        lit(1)
        try { withFrameNanos { }; withFrameNanos { } } finally { lit(-1) }
    }
}

/** What the things in it lie in, unseen or not. */
val LocalEarly = androidx.compose.runtime.compositionLocalOf<Early?> { null }

@Composable
internal fun rememberEarly(): Early {
    val above = LocalEarly.current
    val e = remember(above) { Early(above) }
    LaunchedEffect(e) { Quiet.ahead { e.draw() } }
    return e
}

/** 3.0.55: this page is the one open in its stack, whether its tab is the one shown or not. */
val LocalPageOpen = androidx.compose.runtime.compositionLocalOf { true }

/** 3.0.55: this page has come to its place and stands there: what weighs (a player, a decoder) begins then, not on its way in. */
val LocalPageStands = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Boolean>> { mutableStateOf(true) }

/** 3.0.55: a page kept after it has gone begins at its top the next time it is opened, as one made anew does. */
@Composable
internal fun AtTopAgain(scroll: androidx.compose.foundation.ScrollState) {
    val open = LocalPageOpen.current
    LaunchedEffect(open) { if (!open) { delay(600); scroll.scrollTo(0) } }
}

/** When the app was last touched: what can wait waits until its movements are over. */
object Quiet {
    private val turn = kotlinx.coroutines.sync.Mutex()
    /** There is a graphics chip whose programs are worth making ahead (the JVM's tests have none). */
    private val warms = !android.os.Build.FINGERPRINT.contains("robolectric")
    /** How much is still to be drawn ahead: the tests that measure the first touches wait for it. */
    @Volatile var left = 0; private set
    /** Drawn ahead, all of what [run] draws. */
    suspend fun ahead(run: suspend () -> Unit) { if (warms) { left++; try { run() } finally { left-- } } }
    /** One step of it: what waits comes one after another, each once the app is quiet. */
    suspend fun inTurn(step: suspend () -> Unit) = turn.withLock { wait(); step() }
    @Volatile private var touched = 0L
    fun touch() { touched = android.os.SystemClock.uptimeMillis() }
    /** Until nothing has touched the app for [ms]. */
    suspend fun wait(ms: Long = 1_100) {
        while (touched != 0L) {
            val left = touched + ms - android.os.SystemClock.uptimeMillis()
            if (left <= 0) return
            delay(left)
        }
    }
}

/**
 * 3.0.55: pages one in the place of another, each kept once made and the others made ahead (as in [SlideStack]): [page] comes up
 * out of the one before it, which is gone by the time it is seen. A change during another goes on from there.
 */
@Composable
fun <T : Any> KeptPages(page: T, ahead: List<T>, content: @Composable (T) -> Unit) {
    val made = remember { mutableStateListOf(page) }
    if (page !in made) made.add(page)
    MadeAhead(ahead, made)
    WritingEnds(page)
    var to by remember { mutableStateOf(page) }
    var from by remember { mutableStateOf<T?>(null) }
    val on = remember { Animatable(1f) }
    LaunchedEffect(page) {
        if (page == to) return@LaunchedEffect
        on.snapTo(0f)
        from = to; to = page
        withFrameNanos { }
        on.animateTo(1f, tween(260, easing = LinearEasing))
        from = null
    }
    Box(Modifier.fillMaxSize()) {
        for (p in made.toList()) key(p) {
            val here = p == to
            val early = rememberEarly()
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(if (here) 1f else if (p == from) 0f else -1f)
                    .graphicsLayer {
                        val t = on.value
                        onePicture(from != null && (p == to || p == from) || early.now)
                        when (p) {
                            to -> {
                                val e = if (from == null) 1f else EmphasizedDecelerate.transform(((t - 0.12f) / 0.88f).coerceIn(0f, 1f))
                                alpha = if (from == null) 1f else ((t - 0.12f) / 0.45f).coerceIn(0f, 1f)
                                translationY = 14.dp.toPx() * (1f - e)
                            }
                            from -> alpha = 1f - (t / 0.3f).coerceIn(0f, 1f)
                            else -> alpha = early.light
                        }
                    }
                    .then(HiddenElement(!here))
            ) { CompositionLocalProvider(LocalTabShown provides (LocalTabShown.current && here), LocalPageOpen provides here, LocalEarly provides early) { content(p) } }
        }
    }
}

/**
 * The system's back gesture for a [SlideStack] while [enabled] and its tab is shown. 3.0.33: it reads
 * which tab is shown by itself, so a change of tab recomposes this alone, not the pages.
 */
@Composable
private fun StackBack(
    enabled: Boolean,
    onHeld: (Boolean) -> Unit,
    onProgress: suspend (Float) -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit
) {
    PredictiveBackHandler(enabled = enabled && LocalTabShown.current) { events ->
        try {
            events.collect { e: BackEventCompat ->
                onHeld(true)
                onProgress(e.progress.coerceIn(0f, 1f))
            }
            onHeld(false)
            onBack()
        } catch (c: kotlin.coroutines.cancellation.CancellationException) {
            onHeld(false)
            onCancel()
            throw c
        }
    }
}

/** The page under a [SlideStack]'s page: shown only when its tab is and nothing covers it. 3.0.33: reads the tab by itself. */
@Composable
private fun Covered(covered: Boolean, leaves: Boolean, page: UnderPage, content: @Composable () -> Unit) {
    val tab = LocalTabShown.current
    page.covered = covered
    page.leaves = covered && leaves
    page.tab = tab
    androidx.compose.runtime.CompositionLocalProvider(LocalTabShown provides (tab && !covered), content = content)
}
