package com.abdulrahman.hardsubocr.ui

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.abdulrahman.hardsubocr.core.AssTime
import com.abdulrahman.hardsubocr.video.FrameReel
import com.abdulrahman.hardsubocr.video.VideoProbe
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

// ============================================================================ the hand on a player's time
//
// 3.0.56: what the region screen and the editor's player have of it in common: the frames around a moment kept in memory
// (video/FrameReel.kt), the frame under the playhead over the player's own picture, and what is felt under the finger.

/**
 * The frames around a moment of [uri], for a strip [across] wide: as many as it shows when it is open, and some on either side;
 * as large as this phone has room for. Nothing is opened before the first of them is asked for. [given]: a test's.
 */
@Composable
internal fun rememberFrames(uri: Uri?, across: Dp, given: NearFrames?): NearFrames? {
    val ctx = LocalContext.current
    val frames: NearFrames? = given ?: remember(uri) {
        if (uri == null || android.os.Build.FINGERPRINT.contains("robolectric")) null
        else {
            val most = (across.value / 5f * 1.35f).roundToInt().coerceIn(96, 260)
            val memory = ActivityManager.MemoryInfo().also { (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem
            val bytes = when { memory >= 7e9 -> 96e6; memory >= 5e9 -> 72e6; memory >= 3.3e9 -> 44e6; else -> 24e6 }
            FrameReel(ctx.applicationContext, uri, most, 960, area = (bytes / most / 2).toInt())
        }
    }
    if (frames is FrameReel) {
        DisposableEffect(frames) { onDispose { frames.close() } }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { frames.pause() }
    }
    return frames
}

/** Felt in the hand: strongly, or as a tick. */
internal fun View.feel(strong: Boolean) { performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK) }

/** The frame under the playhead, out of memory, over the player's picture; it leaves softly once the player shows the same one. */
@Composable
internal fun BoxScope.HandPicture(hand: TimeHand) {
    val covering by remember(hand) { derivedStateOf { hand.covering } }
    val alpha by animateFloatAsState(if (covering) 1f else 0f, if (covering) snap() else tween(140), label = "hand")
    Canvas(Modifier.matchParentSize()) {
        val a = if (hand.covering) 1f else alpha
        if (a > 0f) hand.cover()?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = a, filterQuality = FilterQuality.Medium) }
    }
}

// ---------------------------------------------------------------------------- in the editor

/** The hand on the time of the editor's film. */
@Composable
internal fun rememberEditorHand(vm: MainViewModel, slot: PlayerSlot): TimeHand {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val uri = vm.editor.video
    val frames = rememberFrames(uri, LocalConfiguration.current.screenWidthDp.coerceAtMost(760).dp, vm.framesForTest)
    return remember(slot, frames) {
        TimeHand(
            scope, slot, frames,
            // (cut down, as the file's reader has it, and the engine)
            stands = { slot.player?.let { (it.position * 1e6 + 0.01).toLong() } ?: 0L },
            still = {}, felt = { view.feel(it) }
        ).also { vm.editorHandForTest = it }
    }
}

/**
 * What follows what in the editor's player: the hand knows how long the film is and how long a frame of it; what it asked for is
 * the player's again once it is there; the editor knows where the film is ([SubtitleEditor.playheadMs]); a line opened takes the
 * film to it. The frames in memory, and the decoder they come from, are let go while the film plays, when nobody has gone over
 * them for a while, and when the page has gone.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
internal fun EditorHandEffects(vm: MainViewModel, slot: PlayerSlot, hand: TimeHand) {
    val ctx = LocalContext.current
    val ed = vm.editor
    val player = slot.player ?: return
    val length = (player.duration * 1e6).toLong()
    SideEffect { hand.length = length; player.shownSize?.let(ed::filmIs) }
    // 3.0.59: over the lines of a subtitle a finger goes deeper than the frames, and feels where a line begins and ends
    DisposableEffect(hand, ed) {
        hand.deepens = true
        hand.edge = { us, by -> ed.edgeNear((us + 500) / 1000, by / 1000)?.let { it.third * 1000 } }
        onDispose { hand.deepens = false; hand.edge = null }
    }
    LaunchedEffect(hand) { snapshotFlow { hand.depth > 0 }.collect { if (it) vm.s.knowsDepth = true } }
    LaunchedEffect(hand, ed.video) {
        val uri = ed.video ?: return@LaunchedEffect
        val film = withContext(Dispatchers.IO) { runCatching { VideoProbe.probe(ctx, uri) }.getOrNull() } ?: return@LaunchedEffect
        if (film.frameUs > 0) hand.frame = film.frameUs
        // 3.0.62: and when they are shown, where they come evenly: the place of one the film stands on, once it stands there
        val rate = film.rate ?: return@LaunchedEffect
        if (!rate.steady) { ed.framesAre(AssTime.Frames.UNEVEN); return@LaunchedEffect }
        val every = rate.us
        val at = snapshotFlow { if (player.loaded && player.paused && player.settled && !hand.busy) player.position else -1.0 }.mapLatest { if (it >= 0) delay(300); it }.first { it >= 0 }
        ed.framesAre(AssTime.Frames(at * 1000, every / 1000))
    }
    // 3.0.51: the nearest millisecond, as a subtitle file's own times are written (cut down, a frame at 65.0657 s was
    // still before a line that starts on it at 65,066: the line showed a frame late)
    fun ms(us: Double) = Math.round(us / 1000)
    LaunchedEffect(player, hand) {
        snapshotFlow { if (!player.loaded) null else ms(if (hand.busy) hand.shown.toDouble() else player.position * 1e6) }.collect { ed.playheadMs = it }
    }
    DisposableEffect(player, hand) {
        // while it plays, in the same turn as the film's place itself
        player.onPosition = { if (player.loaded && !hand.busy) ed.playheadMs = ms(it * 1e6) }
        onDispose { player.onPosition = null; ed.playheadMs = null }
    }
    LaunchedEffect(player, hand) { snapshotFlow { player.settled && !hand.held && hand.busy }.collect { if (it) hand.landed() } }
    LaunchedEffect(player, hand, ed.selected, player.loaded) {
        val i = ed.selected ?: return@LaunchedEffect
        if (player.loaded) ed.cues.getOrNull(i)?.let { hand.goToLine(it.e.startMs) }
    }
    val here = LocalTabShown.current
    LaunchedEffect(hand, here) { if (!here) hand.leaves() }
    LaunchedEffect(player, hand) {
        snapshotFlow { if (!player.paused && !hand.held) -1L else if (hand.held || hand.fine) -2L else hand.now }.collectLatest { t ->
            if (t == -2L) return@collectLatest
            delay(if (t == -1L) 2_500 else 25_000)
            hand.frames?.pause()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
}

/** The film goes on, or stops. */
internal fun playOrStop(player: MpvPlayer, hand: TimeHand) { if (player.paused) hand.plays(); player.togglePause() }

/** What a touch on the picture did, told for a moment over it: [side] -1 the left of the picture, 1 its right, 0 its middle. */
@androidx.compose.runtime.Immutable
internal class Sign(val icon: ImageVector, val words: String?, val side: Int)

/** [sign], for a moment. */
@Composable
internal fun BoxScope.SignOnPicture(sign: () -> Sign?) {
    val now = sign()
    var last by remember { mutableStateOf<Sign?>(null) }
    val a = remember { Animatable(0f) }
    val s = remember { Animatable(1f) }
    LaunchedEffect(now) {
        if (now == null) return@LaunchedEffect
        last = now
        a.snapTo(1f)
        s.snapTo(0.72f)
        s.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 700f))
        delay(120)
        a.animateTo(0f, tween(260))
        last = null
    }
    val shown = last ?: return
    Column(
        Modifier
            .align(BiasAlignment(shown.side * 0.62f, 0f))
            .graphicsLayer { alpha = a.value; scaleX = s.value; scaleY = s.value }
            .size(if (shown.words == null) 58.dp else 72.dp)
            .background(Color.Black.copy(alpha = 0.52f), CircleShape),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(shown.icon, null, Modifier.size(30.dp), tint = Color.White)
        if (shown.words != null) Text(shown.words, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** What a finger that stays on the picture does, told over it as a film is opened: three times at most, and no more once it has been done. */
@Composable
internal fun BoxScope.HeldTold(vm: MainViewModel, player: MpvPlayer, hand: TimeHand) {
    var told by remember(hand) { mutableStateOf(false) }
    val here = LocalTabShown.current
    LaunchedEffect(hand, player.begun, here) {
        told = false
        if (!here || !player.begun || vm.s.heldFilmTold >= 3) return@LaunchedEffect
        delay(900)
        told = true
        vm.s.heldFilmTold++
        delay(6_500)
        told = false
    }
    LaunchedEffect(hand.fine) { if (hand.fine) { vm.s.heldFilmTold = 99; told = false } }
    val a by animateFloatAsState(if (told) 1f else 0f, tween(if (told) 260 else 200), label = "heldTold")
    if (told || a > 0f) Text(
        "اضغط مطولًا على الصورة للتنقل إطارًا بإطار", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).graphicsLayer { alpha = a }.background(Color.Black.copy(alpha = 0.62f), CircleShape).padding(horizontal = 14.dp, vertical = 5.dp)
    )
}

/** The film opens, or is long on its way to a place: said once it takes longer than a moment. */
@Composable
internal fun BoxScope.OnItsWay(player: MpvPlayer, hand: TimeHand) {
    var late by remember(player) { mutableStateOf(false) }
    // (on a page that is not shown nothing turns: the screen would be drawn anew for it, frame after frame)
    val here = LocalTabShown.current
    LaunchedEffect(player, hand, here) {
        if (!here) { late = false; return@LaunchedEffect }
        snapshotFlow { player.error == null && player.failed == null && (!player.begun || !player.settled && !hand.held && !hand.covering) }.collectLatest { waits ->
            if (waits) delay(if (player.begun) 700 else 350)
            late = waits
        }
    }
    val a by animateFloatAsState(if (late) 1f else 0f, tween(if (late) 220 else 120), label = "onItsWay")
    if (late || a > 0f) Box(Modifier.align(Alignment.Center).graphicsLayer { alpha = a }.size(46.dp).background(Color.Black.copy(alpha = 0.42f), CircleShape), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(25.dp), strokeWidth = 2.6.dp, color = Color.White)
    }
}
