package com.abdulrahman.hardsubocr.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.node.invalidateSemantics
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.ui.theme.AppTheme

/** Full-screen pages opened over the tabs. */
enum class Screen { HOME, ROI }

/** The tabs of the app (3.0.26: the editor). */
enum class Tab { EXTRACT, PROCESS, EDITOR, SETTINGS }

/**
 * Room the navigation takes over a tab: the frosted bar at the bottom of a phone ([bottom]), or the
 * rail on the start side of a wider screen ([start]); [top] is the status bar. [twoPane]: wide enough
 * for two columns side by side, and wider than tall (3.0.54: a tablet held upright has one wide column,
 * as tall as it is, instead of two narrow ones over an empty lower half); [short]: little height (a phone on its side).
 */
data class Chrome(
    val top: Dp,
    val bottom: Dp,
    val start: Dp,
    val wide: Boolean,
    val twoPane: Boolean = wide,
    val short: Boolean = false,
    /** 3.0.54: wide enough for the settings' list beside the page it opens, upright or on its side. */
    val listAndPage: Boolean = twoPane
)

val LocalChrome = staticCompositionLocalOf { Chrome(0.dp, 0.dp, 0.dp, false) }

/** In-window overlay host rendered above all tabs, video, and navigation chrome (avoids native Dialog window stutters over TextureView). */
@androidx.compose.runtime.Stable
class ShellOverlayHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** 3.0.57: what the buttons of the page shown open, made ahead and kept out of sight until then (GlassPopup.kt). */
    val kept = androidx.compose.runtime.mutableStateListOf<@Composable () -> Unit>()
}

/**
 * 3.0.55: until [panel] stands on the overlay, made and laid out though not seen yet: what brings it in begins then, with
 * nothing left to build on the way. (The two began together, and the first steps of the motion were lost in the building.)
 */
internal suspend fun ShellOverlayHost?.stands(panel: @Composable () -> Unit) {
    if (this != null) androidx.compose.runtime.snapshotFlow { content === panel }.first { it }
    androidx.compose.runtime.withFrameNanos { }
    androidx.compose.runtime.withFrameNanos { }
}

val LocalShellOverlay = staticCompositionLocalOf<ShellOverlayHost?> { null }

/** From this width the navigation is a rail at the side (Material "medium" windows: tablets upright, phones on their side). */
val WIDE_FROM = 600.dp

/**
 * From this width the tabs lay their cards out in two columns. 3.0.33: 780 dp, not Material's 840: a
 * phone on its side (834 dp on a Red Magic 12 Pro) had one column stretched across the screen beside the
 * rail, though what is left beside the rail (a phone's width twice over) holds two columns well.
 */
val TWO_PANE_FROM = 780.dp

/** Widest a single column of cards grows on a medium window. */
val COLUMN_MAX = 720.dp

class MainActivity : ComponentActivity() {
    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        Quiet.touch()
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // 3.0.45: the screen at its full refresh rate while the app is on it (ScreenRate.kt)
            ScreenRateEffect()
            // 3.0.26: the status and navigation bars' icons follow the app's light or dark, not only the phone's
            val dark = com.abdulrahman.hardsubocr.ui.theme.Appearance.dark(androidx.compose.foundation.isSystemInDarkTheme())
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                        android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF), android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)
                    ) { dark }
                )
            }
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot()
                }
            }
        }
    }
}

private val REGION_AHEAD = listOf(Screen.ROI)

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var tab by rememberSaveable { mutableStateOf(Tab.EXTRACT) }
    // back from another tab returns to the extraction tab before it leaves the app
    BackHandler(enabled = screen == Screen.HOME && tab != Tab.EXTRACT) { tab = Tab.EXTRACT }
    WritingEnds(vm.setupOpen)
    WritingEndsWithTheKeyboard()

    Box(Modifier.fillMaxSize()) {
    // 3.0.45: under the guided setup the app is out of reach of a screen reader too (only the setup is read)
    // 3.0.55: at the app's very first start the setup covers all of it: the setup is drawn first, and what is under it once that
    // is on the screen (drawn together, they made the first picture wait for both)
    var under by remember { mutableStateOf(!vm.setupOpen) }
    if (!under) LaunchedEffect(Unit) { kotlinx.coroutines.delay(700); under = true }
    Box(Modifier.fillMaxSize().then(if (vm.setupOpen) Modifier.clearAndSetSemantics { } else Modifier).drawWithContent { if (under || !vm.setupOpen) drawContent() }) {
        // 3.0.55: the region screen slides over the tabs, which stay as they were under it. They were taken down when it had
        // come, and built again, every one of them, in the frame that went back to them.
        SlideStack(
            page = screen.takeIf { it != Screen.HOME },
            onBack = { screen = Screen.HOME },
            // a finger across the picture draws a region: only the phone's own gesture takes the screen back
            swipe = false,
            // made ahead while the source is a video: its button is on the screen then
            ahead = if (vm.sourceMode == com.abdulrahman.hardsubocr.data.SourceMode.VIDEO) REGION_AHEAD else emptyList(),
            base = {
                Shell(
                    vm, tab, onTab = { tab = it },
                    onOpenRoi = { screen = Screen.ROI },
                    onOpenEditor = { i -> vm.openInEditor(i); tab = Tab.EDITOR }
                )
            }
        ) { RoiScreen(vm, onBack = { screen = Screen.HOME }) }
    }
    // 3.0.45: the guided setup over everything (SetupFlow.kt): by itself once, then from Settings
    androidx.compose.animation.AnimatedVisibility(
        visible = vm.setupOpen,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(280), initialScale = 0.96f),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)) +
            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(220), targetScale = 0.98f)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            SetupFlow(vm, onClose = { vm.closeSetup() })
        }
    }
    }
}

/**
 * The tabs under frosted glass. A phone held upright has the bar at the bottom: the tabs, and beside
 * them the start / stop button. A wide screen has them as a rail on the start side, and its tabs lay
 * their cards out in two columns. A job that starts brings its tab forward.
 */
@Composable
fun Shell(vm: MainViewModel, tab: Tab, onTab: (Tab) -> Unit, onOpenRoi: () -> Unit, onOpenEditor: (Int) -> Unit) {
    val context = LocalContext.current
    // 3.0.55: the shell itself knows only whether a job runs; how far it is, is read where it is shown. (Every tick of a job,
    // several a second, made the bar and every tab kept behind this one over again.)
    val job = vm.job.collectAsState()
    val running by remember(job) { androidx.compose.runtime.derivedStateOf { job.value is JobState.Running } }
    // 3.0.39: the liquid-glass kit's glass: the page recorded once, every glass over it draws it through its lens
    val backdrop = rememberBackdrop()
    val overlayHost = remember { ShellOverlayHost() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        val m = vm.message
        if (m != null) {
            snackbar.showSnackbar(m)
            vm.message = null
        }
    }
    LaunchedEffect(running) { if (running) onTab(Tab.PROCESS) }
    // 3.0.31: the bar folds as the page scrolls on, and opens as it scrolls back (X's bar), or on a touch
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val foldDistance = with(LocalDensity.current) { 24.dp.toPx() }
    val bar = remember(scope, foldDistance) { BarFold(scope, foldDistance) }
    LaunchedEffect(tab, running) { bar.open() }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.start() }
    // (3.0.62: in the format it is in: an ASS script was given a name that ends in .srt)
    val saveAs = rememberLauncherForActivityResult(NewSubtitle()) { uri ->
        if (uri != null) vm.editor.saveAs(uri, onSaved = { u, e -> vm.editorSaved(u, e) }, onError = { vm.message = it })
    }
    val openSubtitle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.editor.openFile(uri) { vm.message = it }
    }
    // 3.0.39: the main button does what the tab shown is for — and nothing where the tab has nothing to do:
    // extraction starts (or stops) the job; processing stops a running job; the editor saves its subtitle
    // (showing it saved when nothing changed) or opens one; settings have no action but a job's stop.
    val barAction = barActionFor(tab, running, vm.editor.open, vm.editor.open && vm.editor.dirty)
    val action: () -> Unit = {
        when (barAction) {
            BarAction.SAVE, BarAction.SAVED -> if (!vm.saveEditor()) saveAs.launch(vm.editor)
            BarAction.OPEN -> openSubtitle.launch(SUBTITLE_TYPES)
            BarAction.STOP -> vm.stop()
            BarAction.START -> {
                val problem = vm.canStart()
                if (problem != null) {
                    vm.message = problem
                } else {
                    val needAsk = Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needAsk) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.start()
                }
            }
            BarAction.NONE -> {}
        }
    }
    val dirty = vm.editor.open && vm.editor.dirty
    val fractionOf: () -> Float = remember(job) { { (job.value as? JobState.Running)?.progress?.fraction ?: 0f } }
    val items = remember(running, dirty, fractionOf) {
        listOf(
            NavItem("الاستخراج", AppIcons.Subtitles),
            NavItem("المعالجة", AppIcons.Activity, progress = if (running) fractionOf else null),
            NavItem("التحرير", AppIcons.EditNote, dot = dirty),
            NavItem("الإعدادات", AppIcons.Tune)
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE_FROM
        val twoPane = maxWidth >= TWO_PANE_FROM && maxWidth > maxHeight
        val short = maxHeight < 560.dp
        val ld = LocalLayoutDirection.current
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val chrome = if (wide) {
            Chrome(top = top, bottom = safe.calculateBottomPadding() + 20.dp, start = safe.calculateStartPadding(ld) + 16.dp + 76.dp + 12.dp, wide = true, twoPane = twoPane, short = short, listAndPage = maxWidth >= TWO_PANE_FROM)
        } else {
            Chrome(top = top, bottom = navBottom + 12.dp + 66.dp + 24.dp, start = 0.dp, wide = false)
        }

        // 3.0.54: on its side a phone may have its camera on the side across from the rail: the pages keep clear of it
        val acrossRail = if (wide) safe.calculateEndPadding(ld) else 0.dp

        androidx.compose.runtime.SideEffect { PerfProbe.bar = bar }
        val glass = !PerfProbe.noGlass
        // under everything: the ground of the page covers it
        WarmEffects()
        Box(Modifier.fillMaxSize().then(if (glass) Modifier.backdropSource(backdrop) else Modifier).then(if (wide) Modifier else Modifier.nestedScroll(bar.connection))) {
            AppBackground()
            CompositionLocalProvider(
                LocalChrome provides chrome,
                LocalBarFold provides (if (wide) null else bar),
                LocalBackdrop provides (if (glass) backdrop else null),
                LocalShellOverlay provides overlayHost
            ) {
                // 3.0.31: the editor with its video stays when another tab is shown (hidden, its video paused):
                // back to it, the picture is there at once — no new player, no video opened anew
                // 3.0.32: every tab is kept once made (and the others made, hidden, a moment after the start):
                // a tab shown again is only faded in — nothing is built in the frame it appears (building
                // the extraction tab there cost three or four frames, a jolt at the start of the change)
                KeepTabs(tab, keep = { true }, ahead = Tab.entries) { t ->
                    Box(Modifier.fillMaxSize().padding(end = if (t == Tab.EDITOR && vm.editor.fullscreen) 0.dp else acrossRail)) {
                        when (t) {
                            Tab.EXTRACT -> ExtractTab(vm, running, fractionOf, onOpenRoi, onShowProgress = { onTab(Tab.PROCESS) })
                            Tab.PROCESS -> ProcessTab(vm, job, onOpenEditor, onGoExtract = { onTab(Tab.EXTRACT) })
                            Tab.EDITOR -> EditorTab(vm)
                            Tab.SETTINGS -> SettingsScreen(vm, onBack = { onTab(Tab.EXTRACT) }, asTab = true)
                        }
                    }
                }
            }
            // 3.0.27: nothing veils the page under the bar: the glass itself shows what scrolls beneath it
        }

        // 3.0.29: the editor's video on the whole screen: no bar, no rail
        val immersive = tab == Tab.EDITOR && vm.editor.fullscreen && vm.editor.video != null
        if (immersive || !glass) {
            // nothing over the video
        } else if (wide) {
            // 3.0.33: the rail kept clear of the status bar and the screen's foot: centred in what is left,
            // its tabs shorter (down to 50 dp) when a phone on its side has too little height for 62 dp each.
            // 3.0.54: the button's place is kept on every tab, whether the tab has something for it to do or not: the
            // tabs stay where they are when one is chosen, instead of moving up and down as the button came and went
            val safeTop = safe.calculateTopPadding()
            val safeBottom = safe.calculateBottomPadding()
            val railExtent = ((maxHeight - safeTop - safeBottom - 16.dp - (14.dp + 64.dp) - 8.dp) / 4).coerceIn(50.dp, 62.dp)
            Column(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = safe.calculateStartPadding(ld) + 16.dp, top = safeTop + 8.dp, bottom = safeBottom + 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LiquidTabs(backdrop, items, tab.ordinal, { onTab(Tab.entries[it]) }, vertical = true, extent = railExtent, maxExtent = railExtent)
                Box(Modifier.height(14.dp + 64.dp), contentAlignment = Alignment.TopCenter) {
                    ActionSlot(barAction, vertical = true) { a ->
                        LiquidAction(a, null, action)
                    }
                }
            }
        } else {
            // four tabs as wide as fit beside the button (up to 70 dp; up to 76 dp when the tab has no action);
            // the button carries its label where the tabs still keep 64 dp
            val room = maxWidth - 24.dp - 10.dp - 10.dp
            val hasAction = barAction != BarAction.NONE
            val labelled = hasAction && barAction != BarAction.SAVED && (room - 150.dp) / 4 >= 64.dp
            val label = if (!labelled) null else when (barAction) {
                BarAction.START -> startLabel(vm)
                else -> barAction.label
            }
            val maxTabW = ((room + 10.dp) / 4).coerceIn(54.dp, 76.dp)
            val tabTarget = if (!hasAction) maxTabW
            else ((room - (if (labelled) 150.dp else 66.dp)) / 4).coerceIn(54.dp, 70.dp)
            // Critically damped spring matching ActionSlot's expand/shrink so total width changes monotonically with zero jump.
            val tabW = androidx.compose.animation.core.animateDpAsState(tabTarget, spring(1f, 460f), label = "tabW")
            FoldingBar(
                fold = { bar.value },
                openTabs = { tabW.value * 4 + 8.dp },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            ) {
                if (!PerfProbe.noTabs) LiquidTabs(
                    backdrop, items, tab.ordinal, { onTab(Tab.entries[it]) }, vertical = false, extent = { tabW.value }, maxExtent = maxTabW,
                    fold = { bar.value }, foldVelocity = { bar.velocity }, onUnfold = { bar.open() }
                ) else Box(Modifier.size(tabTarget * 4 + 8.dp, 64.dp))
                // 3.0.33: folded, a touch on the button first opens the bar (as X does); open, it acts
                if (!PerfProbe.noAction) ActionSlot(barAction, vertical = false) { a ->
                    LiquidAction(a, label, { if (bar.value > 0.5f) bar.open() else action() })
                }
            }
        }

        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = chrome.bottom - (if (wide) 0.dp else 12.dp), start = chrome.start)
        )

        overlayHost.content?.let { renderOverlay ->
            CompositionLocalProvider(
                LocalChrome provides chrome,
                LocalBackdrop provides (if (glass) backdrop else null)
            ) {
                Box(Modifier.fillMaxSize().zIndex(10f)) { renderOverlay() }
            }
        }
        if (overlayHost.kept.isNotEmpty()) CompositionLocalProvider(
            LocalChrome provides chrome,
            LocalBackdrop provides (if (glass) backdrop else null)
        ) {
            for (one in overlayHost.kept) androidx.compose.runtime.key(one) { Box(Modifier.fillMaxSize().zIndex(11f)) { one() } }
        }
    }
}

/** 3.0.39: what the main button does on [tab] (see Shell). */
fun barActionFor(tab: Tab, running: Boolean, editorOpen: Boolean, dirty: Boolean): BarAction = when (tab) {
    Tab.EXTRACT -> if (running) BarAction.STOP else BarAction.START
    Tab.PROCESS -> if (running) BarAction.STOP else BarAction.NONE
    Tab.EDITOR -> if (!editorOpen) BarAction.OPEN else if (dirty) BarAction.SAVE else BarAction.SAVED
    Tab.SETTINGS -> if (running) BarAction.STOP else BarAction.NONE
}

/**
 * 3.0.39: the main button's place: it comes out of the bar as a drop when its tab has an action (it
 * swells from nothing, a little past its size, and settles), and goes back into it when not; the
 * bar's tabs take the room it leaves. The last action is kept while it goes, so it leaves as it was.
 * The gap beside the tabs lives inside AnimatedVisibility so width shrinks continuously to 0 px with
 * no final-frame snap when the slot unmounts.
 */
@Composable
fun ActionSlot(action: BarAction, vertical: Boolean, content: @Composable (BarAction) -> Unit) {
    var shown by remember { mutableStateOf(action) }
    if (action != BarAction.NONE) shown = action
    val slotSpring = spring<androidx.compose.ui.unit.IntSize>(1f, 460f)
    androidx.compose.animation.AnimatedVisibility(
        visible = action != BarAction.NONE,
        enter = androidx.compose.animation.scaleIn(spring(0.75f, 420f), initialScale = 0.25f) +
            androidx.compose.animation.fadeIn(Motion.quick()) +
            (if (vertical) androidx.compose.animation.expandVertically(slotSpring, Alignment.Top)
            else androidx.compose.animation.expandHorizontally(slotSpring, Alignment.Start)),
        exit = androidx.compose.animation.scaleOut(spring(1f, 520f), targetScale = 0.25f) +
            androidx.compose.animation.fadeOut(Motion.quick()) +
            (if (vertical) androidx.compose.animation.shrinkVertically(slotSpring, Alignment.Top)
            else androidx.compose.animation.shrinkHorizontally(slotSpring, Alignment.Start))
    ) {
        Box(if (vertical) Modifier.padding(top = 14.dp) else Modifier.padding(start = 10.dp)) { content(shown) }
    }
}

/** Whether the tab around is the one shown (false: kept, hidden, under the shown one). */
val LocalTabShown = androidx.compose.runtime.compositionLocalOf { true }

/**
 * The tabs, each kept once made ([keep]; [ahead]: made hidden a moment after the start), shown one at a
 * time. A hidden tab draws nothing, takes no touch and says nothing to TalkBack.
 *
 * 3.0.33: a change of tab moves the way the bar's lens moves — the pages lie side by side in the bar's
 * order, so the one coming slides in from the side the lens goes to, a fifth of the screen, and settles
 * (Material's emphasized deceleration), while the one going leaves the other way and fades out in the
 * first third. The same however far apart the two tabs are; a change made during another carries on
 * from where things are, nothing jumps.
 */
@Composable
fun KeepTabs(current: Tab, keep: (Tab) -> Boolean, ahead: List<Tab> = emptyList(), content: @Composable (Tab) -> Unit) {
    val keepNow by rememberUpdatedState(keep)
    val composed = remember { androidx.compose.runtime.mutableStateListOf(current) }
    if (current !in composed) composed.add(current)
    // the tabs not yet shown are made hidden, one a frame, once the first is up
    // 3.0.56: and once what the first one's own cards open to is made, a hand on the screen first (one made as a card was
    // opened held the card)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(700)
        for (t in ahead) if (t !in composed) Quiet.inTurn {
            if (t !in composed) composed.add(t)
            androidx.compose.runtime.withFrameNanos { }
            kotlinx.coroutines.delay(80)
        }
    }
    WritingEnds(current)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val motion = remember { TabMotion(current) }
    LaunchedEffect(current) {
        if (!motion.begin(current, rtl)) return@LaunchedEffect
        motion.progress.animateTo(1f, androidx.compose.animation.core.tween(400, easing = androidx.compose.animation.core.LinearEasing))
        val gone = motion.from
        motion.from = null
        if (gone != null && !keepNow(gone)) composed.remove(gone)
    }
    Box(Modifier.fillMaxSize()) {
        for (t in composed.toList()) {
            androidx.compose.runtime.key(t) {
                val shown = t == motion.to
                val early = rememberEarly()
                // 3.0.33: the same chain of modifiers shown or hidden — only a flag in it changes. A chain that
                // changed (semantics and touches added or taken off) drew the whole tab anew in the frame of
                // the change: the most of that frame's work, the editor's long list above all.
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(if (shown) 2f else if (t == motion.from) 1f else 0f)
                        .graphicsLayer { motion.place(this, t, early) }
                        .then(HiddenElement(!shown))
                ) {
                    CompositionLocalProvider(LocalTabShown provides shown, LocalEarly provides early) { content(t) }
                }
            }
        }
    }
}

/** Material 3's emphasized deceleration. */
private val Emphasized = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** 3.0.33: the change of tab in motion: which comes, which goes, how far along, and which way. */
@androidx.compose.runtime.Stable
private class TabMotion(first: Tab) {
    var to by mutableStateOf(first)
    var from by mutableStateOf<Tab?>(null)
    val progress = androidx.compose.animation.core.Animatable(1f)
    /** +1: the pages move toward the right of the screen as the lens does, -1 the left. */
    private var way = 1f
    /** Where the one going was when it began to go (a change during another): its place and its light. */
    private var leaveAt = 0f
    private var leaveAlpha = 1f

    /** A new change to [t]: false when there is none (the first showing). */
    suspend fun begin(t: Tab, rtl: Boolean): Boolean {
        if (t == to) return false
        // the one that was coming goes from where it is now
        val p = progress.value
        leaveAt = if (from != null) enterOffset(p) else 0f
        leaveAlpha = if (from != null) enterAlpha(p) else 1f
        val d = kotlin.math.sign((t.ordinal - to.ordinal).toFloat())
        way = if (rtl) -d else d
        from = to
        to = t
        progress.snapTo(0f)
        return true
    }

    // in fifths of the screen's width, along the way the lens goes
    private fun enterOffset(p: Float) = way * 0.2f * (1f - Emphasized.transform(p))
    private fun enterAlpha(p: Float) = androidx.compose.animation.core.FastOutSlowInEasing.transform(((p - 0.08f) / 0.55f).coerceIn(0f, 1f))

    fun place(scope: androidx.compose.ui.graphics.GraphicsLayerScope, t: Tab, early: Early) = with(scope) {
        val p = progress.value
        onePicture(from != null && (t == to || t == from) || early.now)
        when (t) {
            to -> {
                alpha = if (from == null) 1f else enterAlpha(p)
                translationX = if (from == null) 0f else enterOffset(p) * size.width
            }
            from -> {
                val e = Emphasized.transform(p)
                alpha = leaveAlpha * (1f - androidx.compose.animation.core.FastOutLinearInEasing.transform((p / 0.34f).coerceIn(0f, 1f)))
                translationX = (leaveAt + (-way * 0.2f - leaveAt) * e) * size.width
            }
            else -> {
                alpha = early.light
                // (between two points of the screen, as it is on its way: another program than for one that stands on them)
                translationX = if (early.now) 0.4f else 0f
            }
        }
    }
}

/**
 * How folded the bar is (0 open, 1 folded), as X folds its bar. 3.0.32: no longer drawn along by each
 * pixel the page moves (the glass then changed its size on every frame of a scroll): the page pushed on
 * by [thresholdPx] folds it, pulled back as far opens it, and the bar goes all the way on a spring —
 * soft and a little past the end, as a drop settles. Open again too at the top of a page, on a page
 * that cannot scroll at all (a card closed: nothing left to scroll the bar open with), when the page is
 * pulled down at its top, on a touch, and on a change of tab.
 */
@androidx.compose.runtime.Stable
class BarFold(private val scope: kotlinx.coroutines.CoroutineScope, private val thresholdPx: Float) {
    private val anim = androidx.compose.animation.core.Animatable(0f)
    val value: Float get() = anim.value
    /** How fast it folds or opens now (folds a second): the glass leans with it. */
    val velocity: Float get() = anim.velocity
    private var target = 0f
    /** The page's run in one direction: negative pushed on, positive pulled back. */
    private var run = 0f
    private var other = false
    /** 3.0.56: the movement being told of is that of a list in a panel of its own, which ends over the bar: the bar stays. */
    fun aside() { other = true }

    val connection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPostScroll(
            consumed: androidx.compose.ui.geometry.Offset,
            available: androidx.compose.ui.geometry.Offset,
            source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
        ): androidx.compose.ui.geometry.Offset {
            if (other) { other = false; return androidx.compose.ui.geometry.Offset.Zero }
            val dy = consumed.y
            if (dy != 0f) {
                run = if ((dy < 0f) == (run < 0f)) run + dy else dy
                if (run <= -thresholdPx) fold() else if (run >= thresholdPx) open()
            }
            // pulled down at the very top (nothing above to scroll to): open
            if (available.y > 0f && dy == 0f && source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) open()
            return androidx.compose.ui.geometry.Offset.Zero
        }
    }

    fun fold() = to(1f)
    fun open() = to(0f)

    private fun to(t: Float) {
        if (target == t) return
        target = t
        run = 0f
        scope.launch {
            // 3.0.33: drawn together quickly, as a drop; opened gently, spreading out with a touch of stretch
            anim.animateTo(
                t,
                if (t > 0.5f) androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 520f)
                else androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 360f)
            )
        }
    }
}

/** 3.0.32: the bar of the shown tab, for its pages to open when they are at their top. */
val LocalBarFold = staticCompositionLocalOf<BarFold?> { null }

/**
 * 3.0.32: a page's scroll [state] tells the bar: at its top, or with nothing to scroll (a card closed
 * that made it short), the bar opens — it is never left folded where no scroll can open it.
 */
@Composable
fun FoldsBar(state: androidx.compose.foundation.gestures.ScrollableState) {
    val bar = LocalBarFold.current ?: return
    val shown = LocalTabShown.current
    LaunchedEffect(state, bar, shown) {
        if (!shown) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { state.canScrollBackward }
            .collect { above -> if (!above) bar.open() }
    }
}

/**
 * 3.0.31: the bar's two pieces — the tabs, then the action button: open, side by side in the middle;
 * folding, they part, the tabs' circle to the start edge, the button to the end edge (X's bar).
 * The 10 dp gap between them lives inside [ActionSlot]'s AnimatedVisibility so [aw] collapses
 * smoothly to 0 px with no single-frame snap when the button unmounts.
 */
@Composable
fun FoldingBar(fold: () -> Float, openTabs: () -> androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, c ->
        val openTabsPx = openTabs().roundToPx()
        val loose = c.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val tabs = placeables[0]
        val action = placeables.getOrNull(1)
        val aw = action?.width ?: 0
        val h = maxOf(tabs.height, action?.height ?: 0)
        val w = c.maxWidth
        layout(w, h) {
            // the places part and meet within the ends; only the glass itself goes a little past (LiquidTabs)
            val f = fold().coerceIn(0f, 1f)
            // where the two sit open: side by side in the middle (the tabs as long as they are open)
            val group = openTabsPx + aw
            val centred = (w - group) / 2
            val tabsX = (centred * (1f - f)).roundToInt()
            val actionOpen = centred + openTabsPx
            val actionX = (actionOpen + ((w - aw) - actionOpen) * f).roundToInt()
            tabs.placeRelative(tabsX, (h - tabs.height) / 2)
            action?.placeRelative(actionX, (h - action.height) / 2)
        }
    }
}

/** Tests only (the device test): what to leave out to measure what a frame costs, and the bar to fold. */
internal object PerfProbe {
    var noGlass by mutableStateOf(false)
    var noTabs by mutableStateOf(false)
    var noAction by mutableStateOf(false)
    var bar: BarFold? = null
}

/**
 * 3.0.33: a hidden tab says nothing to TalkBack and takes no touch (it lies under the shown one, whose
 * own root is always hit first; it gives way all the same). Shown or hidden is a flag in one node: no
 * modifier comes or goes, nothing is laid out or drawn anew for it.
 */
internal class HiddenElement(val hidden: Boolean) : androidx.compose.ui.node.ModifierNodeElement<HiddenNode>() {
    override fun create() = HiddenNode(hidden)
    override fun update(node: HiddenNode) {
        if (node.hidden != hidden) {
            node.hidden = hidden
            node.invalidateSemantics()
        }
    }
    override fun equals(other: Any?) = other is HiddenElement && other.hidden == hidden
    override fun hashCode() = hidden.hashCode()
}

internal class HiddenNode(var hidden: Boolean) : Modifier.Node(),
    androidx.compose.ui.node.PointerInputModifierNode, androidx.compose.ui.node.SemanticsModifierNode {
    override val shouldClearDescendantSemantics: Boolean get() = hidden
    override fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.applySemantics() {}
    override fun onPointerEvent(
        pointerEvent: androidx.compose.ui.input.pointer.PointerEvent,
        pass: androidx.compose.ui.input.pointer.PointerEventPass,
        bounds: androidx.compose.ui.unit.IntSize
    ) {
        if (hidden && pass == androidx.compose.ui.input.pointer.PointerEventPass.Initial) pointerEvent.changes.forEach { it.consume() }
    }
    override fun onCancelPointerInput() {}
}

/** 3.0.64: and what lies over a whole page with most of it empty: hidden it says nothing either; a touch beside what is on it is not its own, hidden or not. */
internal class UnsaidElement(val hidden: Boolean) : androidx.compose.ui.node.ModifierNodeElement<UnsaidNode>() {
    override fun create() = UnsaidNode(hidden)
    override fun update(node: UnsaidNode) { if (node.hidden != hidden) { node.hidden = hidden; node.invalidateSemantics() } }
    override fun equals(other: Any?) = other is UnsaidElement && other.hidden == hidden
    override fun hashCode() = hidden.hashCode()
}

internal class UnsaidNode(var hidden: Boolean) : Modifier.Node(), androidx.compose.ui.node.SemanticsModifierNode {
    override val shouldClearDescendantSemantics: Boolean get() = hidden
    override fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.applySemantics() {}
}

/**
 * 3.0.33: back for this tab, only while it is the tab shown. It reads which tab is shown by itself, so
 * that a change of tab recomposes this alone and not the screen around it (the editor, say).
 */
@Composable
fun TabBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    BackHandler(enabled = enabled && LocalTabShown.current, onBack = onBack)
}
