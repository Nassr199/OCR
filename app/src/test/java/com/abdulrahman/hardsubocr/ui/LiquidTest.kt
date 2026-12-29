package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.clickable
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.abdulrahman.hardsubocr.ui.theme.AppFonts
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The liquid glass and its controls on the JVM (Robolectric, native graphics): the shader compiles and
 * draws; a drag along the tab bar or the rail reaches every tab from every tab (2.9.0 refused some);
 * the settings scroll on a phone on its side (2.9.0 froze); the switch follows a drag; the title font
 * loads from memory. Pictures go to app/build/shots with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LiquidTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun save(b: Bitmap, name: String) {
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val tabs = listOf(
        NavItem("الاستخراج", AppIcons.Subtitles),
        NavItem("المعالجة", AppIcons.Activity),
        NavItem("الإعدادات", AppIcons.Tune)
    )

    private fun center(text: String): Offset = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center

    private fun drag(from: String, to: String) {
        val a = center(from)
        val b = center(to)
        rule.onRoot().performTouchInput {
            down(a)
            for (i in 1..12) moveTo(a + (b - a) * (i / 12f))
            moveTo(b)
            up()
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun barDragReachesEveryTab(vertical: Boolean) {
        var tab by mutableIntStateOf(0)
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize()) {
                    // 3.0.39: the bar on the liquid-glass kit's glass
                    val backdrop = rememberBackdrop()
                    Box(Modifier.fillMaxSize().backdropSource(backdrop)) { AppBackground() }
                    LiquidTabs(
                        backdrop, tabs, tab, { tab = it }, vertical = vertical,
                        modifier = Modifier.align(if (vertical) Alignment.CenterStart else Alignment.BottomCenter)
                    )
                }
            }
        }
        rule.waitForIdle()
        // 2.9.0: the bar kept the tab it was first drawn with, so once the tab changed a drag back to it was refused
        rule.runOnIdle { tab = 2 }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        drag("الإعدادات", "الاستخراج")
        assertEquals("settings → extraction", 0, tab)
        drag("الاستخراج", "المعالجة")
        assertEquals("extraction → processing", 1, tab)
        drag("المعالجة", "الإعدادات")
        assertEquals("processing → settings", 2, tab)
        drag("الإعدادات", "المعالجة")
        assertEquals("settings → processing", 1, tab)
        drag("المعالجة", "الاستخراج")
        assertEquals("processing → extraction", 0, tab)
        drag("الاستخراج", "الإعدادات")
        assertEquals("extraction → settings", 2, tab)
    }

    /**
     * 3.0.32: pushed on, the bar folds; a page that can no longer scroll (a card closed made it short)
     * opens it again — it was left folded, with no scroll left to open it with.
     */
    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun bar_folds_and_opens_when_the_page_cannot_scroll() {
        var many by mutableStateOf(true)
        var bar: BarFold? = null
        rule.setContent {
            AppTheme {
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val b = androidx.compose.runtime.remember { BarFold(scope, 40f) }
                bar = b
                CompositionLocalProvider(LocalBarFold provides b) {
                    Box(Modifier.fillMaxSize().nestedScroll(b.connection)) {
                        val list = androidx.compose.foundation.lazy.rememberLazyListState()
                        FoldsBar(list)
                        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = list) {
                            items(if (many) 60 else 2) { Text("سطر $it", Modifier.size(300.dp, 48.dp)) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f, durationMillis = 300) }
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        assertTrue("folded: ${bar?.value}", (bar?.value ?: 0f) > 0.9f)
        many = false
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        assertTrue("open again: ${bar?.value}", (bar?.value ?: 1f) < 0.1f)
    }

    /** 3.0.30: a quick tap on a tab chooses it (3.0.29's bar moved only with a swipe: a tap went back). */
    private fun barTapReachesEveryTab(vertical: Boolean) {
        var tab by mutableIntStateOf(0)
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize()) {
                    val backdrop = rememberBackdrop()
                    Box(Modifier.fillMaxSize().backdropSource(backdrop)) { AppBackground() }
                    LiquidTabs(
                        backdrop, tabs, tab, { tab = it }, vertical = vertical,
                        modifier = Modifier.align(if (vertical) Alignment.CenterStart else Alignment.BottomCenter)
                    )
                }
            }
        }
        rule.waitForIdle()
        for ((label, want) in listOf("الإعدادات" to 2, "المعالجة" to 1, "الاستخراج" to 0, "المعالجة" to 1, "الإعدادات" to 2)) {
            val at = center(label)
            rule.onRoot().performTouchInput { down(at); advanceEventTime(40); up() }
            rule.mainClock.advanceTimeBy(800)
            rule.waitForIdle()
            assertEquals("tap $label", want, tab)
        }
        // 3.0.31: quick taps far apart, then rest: the lens is not left stretched nor pressed
        for (label in listOf("الإعدادات", "الاستخراج", "المعالجة", "الإعدادات")) {
            val at = center(label)
            rule.onRoot().performTouchInput { down(at); advanceEventTime(30); up() }
            rule.mainClock.advanceTimeBy(48)
        }
        rule.mainClock.advanceTimeBy(2_500)
        rule.waitForIdle()
        val (speed, press) = LiquidTabsProbe.rest()
        assertTrue("lens at rest: speed $speed press $press", kotlin.math.abs(speed) < 0.01f && press < 0.01f)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun bar_tap_reaches_every_tab() = barTapReachesEveryTab(vertical = false)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi")
    fun rail_tap_reaches_every_tab() = barTapReachesEveryTab(vertical = true)

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun bar_drag_reaches_every_tab() = barDragReachesEveryTab(vertical = false)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi")
    fun rail_drag_reaches_every_tab() = barDragReachesEveryTab(vertical = true)

    /**
     * Every move of the lens is liquid, however it was chosen. 3.0.1 snapped the lens onto a tapped item
     * (the tap re-laid the items before the move began), so a tap jumped; only right after a drag, with
     * the lens still settling, did it travel. Here three taps, each after a wait: each must travel lifted
     * into glass and land at rest.
     */
    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun every_tap_moves_the_lens_as_liquid_glass() {
        var sel by mutableIntStateOf(0)
        var g = 0f
        var peak = 0f
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LiquidSelector(sel, { sel = it }, LensRest.fill(Color.Gray)) {
                        // read on every frame the lens changes: the highest value of each move is kept
                        g = glass
                        peak = maxOf(peak, g)
                        androidx.compose.foundation.layout.Row {
                            for (i in 0 until 3) {
                                Box(
                                    Modifier.size(80.dp, 48.dp).liquidItem(i)
                                        .selectable(selected = i == sel, interactionSource = null, indication = null) { sel = i },
                                    contentAlignment = Alignment.Center
                                ) { Text("خيار $i") }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        fun tapPeak(text: String): Float {
            peak = 0f
            rule.onNodeWithText(text).performClick()
            rule.waitForIdle() // runs every frame of the move
            val p = peak
            rule.mainClock.advanceTimeBy(3_000) // and a wait: the next tap starts from rest
            rule.waitForIdle()
            return p
        }
        val peaks = listOf(tapPeak("خيار 1"), tapPeak("خيار 2"), tapPeak("خيار 1"))
        println("glass at its peak on each tap: $peaks")
        assertEquals("the last tap chose", 1, sel)
        for (p in peaks) assertTrue("each tap lifts the lens into glass (peaks $peaks)", p >= HOP - 0.02f)
        assertTrue("and it lands at rest", g < 0.05f)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi")
    fun landscape_settings_page_scrolls() {
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(LocalChrome provides Chrome(top = 0.dp, bottom = 0.dp, start = 0.dp, wide = true, twoPane = true, short = true)) {
                    SettingsPageScreen("اختبار", onBack = null) {
                        repeat(40) { Text("سطر رقم $it") }
                    }
                }
            }
        }
        rule.waitForIdle()
        val before = rule.onNodeWithText("سطر رقم 0").fetchSemanticsNode().boundsInRoot.top
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 300) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val after = rule.onNodeWithText("سطر رقم 0").fetchSemanticsNode().boundsInRoot.top
        assertTrue("the page must scroll on a phone on its side (top $before → $after)", after < before - 50f)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun switch_follows_a_drag_and_a_tap() {
        var on by mutableStateOf(false)
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LiquidSwitch(on, { on = it })
                }
            }
        }
        rule.waitForIdle()
        val box = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val c = box.center
        // right to left (on, in Arabic)
        rule.onRoot().performTouchInput {
            down(c + Offset(25.dp.toPx(), 0f))
            for (i in 1..10) moveTo(c + Offset(25.dp.toPx() - 5.dp.toPx() * i, 0f))
            up()
        }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        assertTrue("dragged toward on", on)
        rule.onRoot().performTouchInput { click(c) }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        assertTrue("tapped off", !on)
    }

    /**
     * 3.0.36: a switch draws its track and its thumb in a software draw too (a software canvas cannot run
     * a RenderEffect: 3.0.39's kit glass draws the knob plain there) without failing — 3.0.0's own glass
     * once looped in such a draw (StackOverflowError).
     */
    @Test
    fun switch_draws_in_a_software_canvas() {
        var on by mutableStateOf(false)
        rule.setContent { AppTheme { Box(Modifier.size(160.dp), contentAlignment = Alignment.Center) { LiquidSwitch(on, { on = it }) } } }
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val drew = runCatching { v.draw(Canvas(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888))) }
        assertTrue("the switch drew: ${drew.exceptionOrNull()}", drew.isSuccess)
    }

    /**
     * 3.0.39: the liquid-glass kit's shader (GlassEngine.kt) compiles — in Robolectric's Skia, in its
     * older form (`sample(content, p)`), so a mistake in the AGSL is caught here and not on a phone.
     */
    @Test
    fun kit_glass_shader_compiles() {
        // (3.0.57: and the small one of the frame of what opens over the page)
        for ((name, source, least) in listOf(Triple("the kit's glass", KIT_GLASS_SOURCE, 30), Triple("its frame", KIT_FRAME_SKSL, 7))) {
            val made = runCatching { android.graphics.RuntimeShader(source) }
            assertTrue("$name compiled: ${made.exceptionOrNull()}", made.isSuccess)
            // and takes every uniform it declares, at its size
            val shader = made.getOrThrow()
            val sizes = mapOf("float" to 1, "float2" to 2, "float3" to 3, "float4" to 4)
            val uniforms = Regex("uniform (float[234]?)\\s+(\\w+);").findAll(source).map { it.groupValues[2] to sizes.getValue(it.groupValues[1]) }.toList()
            assertTrue("$name, uniforms found: ${uniforms.size}", uniforms.size >= least)
            for ((u, n) in uniforms) {
                val set = runCatching { shader.setFloatUniform(u, FloatArray(n) { 0.5f }) }
                assertTrue("$name, uniform $u: ${set.exceptionOrNull()}", set.isSuccess)
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun bar_transition_extract_to_settings_has_no_horizontal_glitch() {
        var action by mutableStateOf(BarAction.START)
        var selected by mutableIntStateOf(0)
        val fourTabs = listOf(
            NavItem("الاستخراج", AppIcons.Subtitles),
            NavItem("المعالجة", AppIcons.Activity),
            NavItem("التحرير", AppIcons.EditNote),
            NavItem("الإعدادات", AppIcons.Tune)
        )
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize()) {
                    val backdrop = rememberBackdrop()
                    Box(Modifier.fillMaxSize().backdropSource(backdrop)) { AppBackground() }
                    val hasAction = action != BarAction.NONE
                    val tabTarget = if (!hasAction) 76.dp else 70.dp
                    val tabW by androidx.compose.animation.core.animateDpAsState(
                        tabTarget,
                        androidx.compose.animation.core.spring(1f, 460f),
                        label = "testTabW"
                    )
                    FoldingBar(
                        fold = { 0f },
                        openTabs = { tabW * 4 + 8.dp },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxSize()
                    ) {
                        LiquidTabs(
                            backdrop, fourTabs, selected, { selected = it }, vertical = false,
                            extent = { tabW }, maxExtent = 76.dp,
                            modifier = Modifier.semantics { testTag = "tabs_bar" }
                        )
                        ActionSlot(action, vertical = false) { a ->
                            LiquidAction(a, null, {})
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val before = rule.onNode(androidx.compose.ui.test.hasTestTag("tabs_bar")).fetchSemanticsNode().boundsInRoot
        rule.mainClock.autoAdvance = false
        try {
            // Switch Extract (has action) -> Settings (no action), sampling every 16 ms frame.
            selected = 3
            action = BarAction.NONE
            val rights = ArrayList<Float>()
            val lefts = ArrayList<Float>()
            rights += before.right
            lefts += before.left
            repeat(45) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
                val b = rule.onNode(androidx.compose.ui.test.hasTestTag("tabs_bar")).fetchSemanticsNode().boundsInRoot
                rights += b.right
                lefts += b.left
            }
            // In RTL, moving from Extract (action on left) to Settings (centred) moves right edge strictly leftwards (decreasing),
            // and never snaps suddenly on a late frame when AnimatedVisibility unmounts.
            for (i in 1 until rights.size) {
                assertTrue("right edge must not jump back right at frame $i: ${rights[i - 1]} -> ${rights[i]}", rights[i] <= rights[i - 1] + 1.5f)
                assertTrue("left edge must not jump back right at frame $i: ${lefts[i - 1]} -> ${lefts[i]}", lefts[i] <= lefts[i - 1] + 1.5f)
            }
            val lateSteps = (18 until rights.size).map { kotlin.math.abs(rights[it] - rights[it - 1]) }
            val maxLateJump = lateSteps.maxOrNull() ?: 0f
            assertTrue("no final-frame unmount snap (max late jump ${maxLateJump}px, rights=${rights.takeLast(12)})", maxLateJump < 4.5f)
            assertTrue("bar recentered smoothly (${rights.first()} -> ${rights.last()})", rights.first() - rights.last() > 30f)

            // And switching back Settings -> Extract moves right edge smoothly rightwards with no glitch.
            selected = 0
            action = BarAction.START
            val backRights = ArrayList<Float>()
            backRights += rights.last()
            repeat(45) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
                val b = rule.onNode(androidx.compose.ui.test.hasTestTag("tabs_bar")).fetchSemanticsNode().boundsInRoot
                backRights += b.right
            }
            for (i in 1 until backRights.size) {
                assertTrue("return right edge monotonic at frame $i: ${backRights[i - 1]} -> ${backRights[i]}", backRights[i] >= backRights[i - 1] - 1.5f)
            }
            assertEquals("returned to Extract right edge", before.right, backRights.last(), 2.5f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun folding_bar_taps_through_extract_process_settings_extract() {
        var tab by mutableStateOf(Tab.EXTRACT)
        val fourTabs = listOf(
            NavItem("الاستخراج", AppIcons.Subtitles),
            NavItem("المعالجة", AppIcons.Activity),
            NavItem("التحرير", AppIcons.EditNote),
            NavItem("الإعدادات", AppIcons.Tune)
        )
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize()) {
                    val backdrop = rememberBackdrop()
                    Box(Modifier.fillMaxSize().backdropSource(backdrop)) { AppBackground() }
                    val barAction = barActionFor(tab, running = false, editorOpen = false, dirty = false)
                    val hasAction = barAction != BarAction.NONE
                    val tabTarget = if (!hasAction) 76.dp else 70.dp
                    val tabW by androidx.compose.animation.core.animateDpAsState(
                        tabTarget,
                        androidx.compose.animation.core.spring(1f, 460f),
                        label = "tapTabW"
                    )
                    FoldingBar(
                        fold = { 0f },
                        openTabs = { tabW * 4 + 8.dp },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxSize()
                    ) {
                        LiquidTabs(
                            backdrop, fourTabs, tab.ordinal, { tab = Tab.entries[it] },
                            vertical = false, extent = { tabW }, maxExtent = 76.dp
                        )
                        ActionSlot(barAction, vertical = false) { a ->
                            LiquidAction(a, null, {})
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        for ((label, want) in listOf(
            "المعالجة" to Tab.PROCESS,
            "الإعدادات" to Tab.SETTINGS,
            "الاستخراج" to Tab.EXTRACT,
            "الإعدادات" to Tab.SETTINGS,
            "التحرير" to Tab.EDITOR,
            "الاستخراج" to Tab.EXTRACT
        )) {
            val at = center(label)
            rule.onRoot().performTouchInput { down(at); advanceEventTime(40); up() }
            rule.mainClock.advanceTimeBy(1_200)
            rule.waitForIdle()
            assertEquals("tap $label at $at", want, tab)
        }
    }

    @Test
    fun touch_light_obeys_surface_vs_button_rules() {
        // Surface press (tab bar, lens, switch, slider, checkbox): LIGHT only, zero button GLOW, fixed at landing point.
        val surface = GlassTouch()
        surface.surfaceDown(Offset(12f, -4f))
        surface.moveTo(Offset(99f, 55f))
        assertEquals("press light must stay anchored where press landed", Offset(12f, -4f), surface.at)
        repeat(10) { surface.step(1f / 60f, small = false) }
        assertTrue("surface press raises LIGHT (${surface.light})", surface.light > 0.4f)
        assertEquals("surface press must NEVER emit button GLOW", 0f, surface.glow, 1e-4f)
        assertEquals("surface press must not drive button press spring", 0f, surface.press, 1e-4f)
        surface.up()
        repeat(60) { surface.step(1f / 60f, small = false) }
        assertTrue("surface light settles back to 0", surface.light < 0.01f)

        // Button press: press spring + GLOW + LIGHT, fixed at landing point.
        val btn = GlassTouch()
        btn.buttonDown(Offset(-8f, 6f))
        btn.moveTo(Offset(50f, 50f))
        assertEquals("button light stays anchored where press landed", Offset(-8f, 6f), btn.at)
        repeat(8) { btn.step(1f / 60f, small = true) }
        assertTrue("button press drives press spring (${btn.press})", btn.press > 0.5f)
        assertTrue("button press emits GLOW (${btn.glow})", btn.glow > 0.7f)
        assertTrue("button press emits LIGHT (${btn.light})", btn.light > 0.3f)

        // Soft brief choice flash on lens landing: GLOW.select (0.45), never full button glow (1.0).
        val lens = GlassTouch()
        lens.choiceFlash(brief = true)
        var peakGlow = 0f
        repeat(60) {
            lens.step(1f / 60f, small = false)
            peakGlow = maxOf(peakGlow, lens.glow)
        }
        assertTrue("choice flash peaks softly near 0.45 (got $peakGlow)", peakGlow in 0.25f..0.52f)
        assertTrue("choice flash fades quickly", lens.glow < 0.02f)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi")
    fun liquid_controls_interact_and_draw_in_software() {
        var clicks by mutableIntStateOf(0)
        var checked by mutableStateOf(false)
        var sliderVal by mutableStateOf(0.25f)
        var dialogOpen by mutableStateOf(true)
        rule.setContent {
            AppTheme {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    LiquidButton(onClick = { clicks++ }, material = GlassMaterial.Tinted) { Text("زر زجاجي") }
                    LiquidButton(onClick = { clicks++ }, material = GlassMaterial.Clear) { Text("زر شفاف") }
                    LiquidCheckbox(checked = checked, onCheckedChange = { checked = it })
                    LiquidSlider(value = sliderVal, onValueChange = { sliderVal = it }, valueRange = 0f..1f, steps = 4)
                    if (dialogOpen) {
                        LiquidDialog(
                            onDismissRequest = { dialogOpen = false },
                            title = "تأكيد الاختبار",
                            description = "نافذة زجاجية حقيقية",
                            actions = listOf(
                                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { dialogOpen = false },
                                LiquidDialogAction("موافق", DialogActionStyle.Solid) { clicks++; dialogOpen = false }
                            )
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("موافق").performClick()
        rule.waitForIdle()
        assertEquals("dialog action ran", 1, clicks)
        assertTrue("dialog closed", !dialogOpen)

        rule.onNodeWithText("زر زجاجي").performClick()
        rule.onNodeWithText("زر شفاف").performClick()
        rule.waitForIdle()
        assertEquals("both liquid buttons clicked", 3, clicks)

        val v = rule.activity.window.decorView
        val drew = runCatching { v.draw(Canvas(Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888))) }
        assertTrue("liquid controls drew in software: ${drew.exceptionOrNull()}", drew.isSuccess)
    }

    @Test
    fun title_font_loads_from_memory() {
        val f = listOf(
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
        ).map(::File).firstOrNull { it.exists() }
        Assume.assumeTrue("no system font to try the loader with", f != null)
        val tf = AppFonts.typefaceFrom(rule.activity, f!!.readBytes(), 700)
        assertNotNull(tf)
        val b = Bitmap.createBitmap(600, 120, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(android.graphics.Color.rgb(15, 23, 22))
        c.drawText("HardSub OCR 3.0", 20f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 56f; color = android.graphics.Color.WHITE })
        save(b, "font_loader_check")
    }

    @Test
    fun cue_text_edit_preserves_fix_rtl_while_editing_naturally() {
        // File with Subtitle Edit "Fix RTL via Unicode" (RLE/PDF wrapping)
        val raw = com.abdulrahman.hardsubocr.core.Rtl.embed("هل أنت بخير؟\nنعم، بخير.")
        assertTrue("embedded text starts with RLE", CueTextEdit.hasEmbedding(raw))

        val editable = CueTextEdit.toEditable(raw)
        assertEquals("هل أنت بخير؟\nنعم، بخير.", editable)

        // Simulating cursor at the visual end (after '؟') pressing Backspace deletes '؟' cleanly!
        val afterBackspace = editable.replaceFirst("؟", "")
        val saved = CueTextEdit.fromEditable(afterBackspace, hadEmbedding = true)
        assertEquals(com.abdulrahman.hardsubocr.core.Rtl.embed("هل أنت بخير\nنعم، بخير."), saved)

        // Plain Arabic (or Reverse RTL output without RLE/PDF) is NEVER modified or wrapped!
        val reversed = com.abdulrahman.hardsubocr.core.Rtl.reverseStartEnd("هل أنت بخير؟")
        assertTrue("Reverse RTL has no RLE/PDF", !CueTextEdit.hasEmbedding(reversed))
        assertEquals(reversed, CueTextEdit.toEditable(reversed))
        assertEquals("هل أنت بخير", CueTextEdit.fromEditable("هل أنت بخير", hadEmbedding = false))

        // Cursor offset mapping for cue splitting skips invisible RLE/PDF accurately
        val splitEditableIdx = editable.indexOf('\n')
        val rawIdx = CueTextEdit.editableToRawOffset(raw, splitEditableIdx)
        assertEquals('\n', raw[rawIdx])

        // Find/Replace highlight range maps accurately into editable text
        val matchStart = raw.indexOf("بخير")
        val rawHit = com.abdulrahman.hardsubocr.core.FindReplace.Found(line = 0, index = matchStart, text = "بخير")
        val mapped = CueTextEdit.mapFindHit(rawHit, line = 0, raw = raw)!!
        assertEquals("بخير", editable.substring(mapped.index, mapped.index + mapped.text.length))
    }

    @Test
    fun subtitle_editor_sync_point_replaces_duplicate_start_time() {
        val ed = MainViewModel(rule.activity.application).editor
        ed.previewForTest(
            "test",
            listOf(
                com.abdulrahman.hardsubocr.core.SubEntry(1000, 2000, "السطر الأول"),
                com.abdulrahman.hardsubocr.core.SubEntry(1000, 2500, "سطر بنفس البداية"),
                com.abdulrahman.hardsubocr.core.SubEntry(5000, 6000, "السطر الثالث")
            ),
            emptyList(),
            null
        )
        ed.setSyncPoint(0, 1500)
        assertEquals(1, ed.syncPointsNow().size)
        // Setting a sync point on cue 1 (same original startMs = 1000) replaces cue 0's point, matching SE v5.5.0-rc6
        ed.setSyncPoint(1, 1800)
        val pts = ed.syncPointsNow()
        assertEquals(1, pts.size)
        assertEquals(1, pts[0].index)
        assertEquals(1800L, pts[0].videoMs)

        ed.setSyncPoint(2, 5800)
        assertEquals(2, ed.syncPointsNow().size)
        ed.removeSyncPoint(ed.cues[1].id)
        assertEquals(1, ed.syncPointsNow().size)
        assertEquals(2, ed.syncPointsNow()[0].index)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun point_sync_page_sets_and_applies_sync_point_without_video() {
        val vm = MainViewModel(rule.activity.application)
        vm.editor.previewForTest(
            "no_video",
            listOf(
                com.abdulrahman.hardsubocr.core.SubEntry(1_000, 2_500, "مرحبًا بكم في الحلقة"),
                com.abdulrahman.hardsubocr.core.SubEntry(5_000, 6_500, "هل أنت مستعد؟")
            ),
            emptyList(),
            null
        )
        var closed = false
        rule.setContent {
            AppTheme {
                PointSyncPage(vm = vm, slot = null, initialViaOther = false, onClose = { closed = true })
            }
        }
        rule.waitForIdle()
        // Tap first subtitle line -> SetSyncPointDialog opens with ZERO video attached
        rule.onNodeWithText("مرحبًا بكم في الحلقة").performClick()
        rule.waitForIdle()
        // Step +1 second using stepper, then confirm point
        rule.onNodeWithText("+1ث").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("حفظ النقطة").performClick()
        rule.waitForIdle()
        assertEquals(1, vm.editor.syncPointsNow().size)
        assertEquals(2_000L, vm.editor.syncPointsNow()[0].videoMs)
        // Apply sync -> both lines shift by +1000ms and page closes
        rule.onNodeWithText("تطبيق (1)").performClick()
        rule.waitForIdle()
        assertTrue("PointSyncPage closed after apply", closed)
        assertEquals(2_000L, vm.editor.cues[0].e.startMs)
        assertEquals(6_000L, vm.editor.cues[1].e.startMs)
    }

    /** The editor's tools as the editor has them: the three dots, and what their glass grows into. */
    private fun toolsOn(menu: EditorMenu, vm: MainViewModel, wide: Boolean, open: androidx.compose.runtime.MutableState<Boolean>, host: ShellOverlayHost = ShellOverlayHost()) = rule.setContent {
        AppTheme {
            CompositionLocalProvider(
                LocalShellOverlay provides host,
                LocalChrome provides if (wide) Chrome(top = 24.dp, bottom = 20.dp, start = 104.dp, wide = true, twoPane = true, short = true) else Chrome(top = 24.dp, bottom = 102.dp, start = 0.dp, wide = false),
                LocalTabShown provides true
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(12.dp)) {
                        EditorToolsButton(vm, open.value, { open.value = it }, menu, onSaveIn = {}, onMoreTiming = {}, onReadIn = {})
                    }
                    for (one in host.kept) one()
                }
            }
        }
    }

    private fun someLines() = MainViewModel(rule.activity.application).also {
        it.editor.previewForTest("clip", listOf(com.abdulrahman.hardsubocr.core.SubEntry(1_000, 2_500, "أضنة في السبعينات"), com.abdulrahman.hardsubocr.core.SubEntry(5_000, 6_500, "أول من يجد جوزة قطن تفتحت")), emptyList(), null)
    }

    @Test
    @Config(qualifiers = "w834dp-h390dp-land-xxhdpi")
    fun editor_tools_grow_out_of_the_dots_and_run_in_landscape() {
        val open = mutableStateOf(false)
        var points = false
        val menu = EditorMenu(
            listOf(EditorTool(AppIcons.FileOpen, "فتح ترجمة") {}, EditorTool(AppIcons.Save, "حفظ باسم", opens = ToolOpens.PANEL, panel = PanelTool.SAVE)),
            listOf(
                EditorToolGroup("التوقيت", listOf(EditorTool(AppIcons.Clock, "إزاحة التوقيت", opens = ToolOpens.PANEL, panel = PanelTool.SHIFT), EditorTool(AppIcons.SetStart, "مزامنة بالنقاط", opens = ToolOpens.PAGE) { points = true })),
                EditorToolGroup("النص", listOf(EditorTool(AppIcons.Encoding, "الترميز", value = "UTF-8", opens = ToolOpens.PANEL, panel = PanelTool.ENCODING)))
            )
        )
        val vm = someLines()
        toolsOn(menu, vm, wide = true, open = open)
        rule.waitForIdle()
        // out of sight it cannot be touched, nor is it told of
        rule.onNodeWithText("مزامنة بالنقاط").assertDoesNotExist()
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        // a small tool opens in the same glass, and back leads to the menu
        rule.onNodeWithText("إزاحة التوقيت").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onNodeWithText("تأخير").performClick()
        rule.waitForIdle()
        assertEquals("the times go with the button", 1_000L + vm.s.syncAdjustMs, vm.editor.cues[0].e.startMs)
        assertTrue("still open: another step may follow", open.value)
        rule.onNodeWithContentDescription("رجوع").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onNodeWithText("مزامنة بالنقاط").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        assertTrue("the tool that needs a page is run", points)
        assertTrue("and the panel stays: the page comes over it", open.value)
        rule.onNodeWithText("إزاحة التوقيت").assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        assertTrue("back from the menu puts it into its button", !open.value)
        rule.onNodeWithText("إزاحة التوقيت").assertDoesNotExist()
    }

    /** 3.0.58, his words: «when I go into one of the options and come back, the list is to stay open»: where it was, to the point. */
    @Test
    @Config(qualifiers = "w411dp-h420dp-port-xxhdpi")
    fun back_from_a_tool_the_menu_is_where_it_was() {
        val open = mutableStateOf(false)
        val many = List(9) { k -> EditorTool(AppIcons.SetStart, "أداة $k") {} }
        toolsOn(
            EditorMenu(listOf(EditorTool(AppIcons.FileOpen, "فتح ترجمة") {}), listOf(EditorToolGroup("التوقيت", many), EditorToolGroup("النص", listOf(EditorTool(AppIcons.Encoding, "الترميز", value = "UTF-8", opens = ToolOpens.PANEL, panel = PanelTool.ENCODING))))),
            someLines(), wide = false, open = open
        )
        rule.waitForIdle()
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        rule.onNodeWithText("الترميز").performScrollTo()
        rule.waitForIdle()
        fun at(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot
        val was = at("الترميز"); val beside = at("أداة 8")
        repeat(2) {
            rule.onNodeWithText("الترميز").performClick()
            rule.mainClock.advanceTimeBy(900)
            rule.waitForIdle()
            rule.onNodeWithText("ترميز الحفظ").assertExists()
            rule.onNodeWithText("أداة 8").assertDoesNotExist()
            rule.onNodeWithText("ترميز آخر").performScrollTo().performClick()
            rule.mainClock.advanceTimeBy(900)
            rule.waitForIdle()
            rule.onNodeWithText("كل الترميزات").assertExists()
            repeat(2) { rule.onNodeWithContentDescription("رجوع").performClick(); rule.mainClock.advanceTimeBy(900); rule.waitForIdle() }
            assertTrue("the panel is open", open.value)
            assertEquals("the row is where it was in the list", was, at("الترميز"))
            assertEquals(beside, at("أداة 8"))
        }
    }

    /** A page opened over the page with the open panel: it covers both and takes the touches; gone, the panel is there, at its place, and can be used. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun a_page_comes_over_the_open_panel_and_leaves_it_as_it_was() {
        val open = mutableStateOf(false)
        val page = mutableStateOf<Int?>(null)
        var touched = 0
        var ran = 0
        val host = ShellOverlayHost()
        val menu = EditorMenu(listOf(EditorTool(AppIcons.FileOpen, "فتح ترجمة") { ran++ }), listOf(EditorToolGroup("التوقيت", listOf(EditorTool(AppIcons.Sync, "مزامنة تلقائية", opens = ToolOpens.PAGE) { page.value = 2 }, EditorTool(AppIcons.Clock, "إزاحة التوقيت", opens = ToolOpens.PANEL, panel = PanelTool.SHIFT)))))
        val vm = someLines()
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(LocalShellOverlay provides host, LocalChrome provides Chrome(top = 24.dp, bottom = 102.dp, start = 0.dp, wide = false), LocalTabShown provides true) {
                    Box(Modifier.fillMaxSize()) {
                        SlideStack(page.value, onBack = { page.value = null }, base = {
                            Box(Modifier.fillMaxSize()) { Box(Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(12.dp)) { EditorToolsButton(vm, open.value, { open.value = it }, menu, onSaveIn = {}, onMoreTiming = {}, onReadIn = {}) } }
                        }) { Box(Modifier.fillMaxSize().clickable { touched++ }) { androidx.compose.material3.Text("صفحة المزامنة") } }
                        for (one in host.kept) one()
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        fun at(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot
        val was = at("إزاحة التوقيت")
        rule.onNodeWithText("مزامنة تلقائية").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        assertTrue("still open under the page", open.value)
        rule.onNodeWithText("إزاحة التوقيت").assertDoesNotExist()
        rule.onRoot().performTouchInput { down(was.center); advanceEventTime(40); up() }
        rule.waitForIdle()
        assertEquals("the page over it takes the touch", 1, touched)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(1_200)
        rule.waitForIdle()
        assertEquals("back shuts the page alone", null, page.value)
        assertTrue("the panel is open", open.value)
        assertEquals("at its place", was, at("إزاحة التوقيت"))
        rule.onNodeWithText("إزاحة التوقيت").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        rule.onNodeWithText("تأخير").assertExists()
        rule.onNodeWithContentDescription("رجوع").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        rule.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.9f)); advanceEventTime(40); up() }
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        assertTrue("a touch beside it shuts it", !open.value)
        assertEquals("and nothing on it was chosen", 0, ran)
        // back twice in a hurry: the page, and then the panel, though the page is still on its way out
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        rule.onNodeWithText("مزامنة تلقائية").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(96)
        assertEquals(null, page.value); assertTrue(open.value)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.autoAdvance = true
        rule.mainClock.advanceTimeBy(1_200)
        rule.waitForIdle()
        assertTrue("the second press shuts the panel", !open.value)
    }

    /** Into a tool and out of it: the glass and what is on it go by one spring, the way back the way there. */
    @Test
    fun into_a_tool_and_out_of_it_are_one_movement() {
        val m = PopupMotion()
        m.sized(300f, 800f); m.deep(0); m.go(1f)
        for (k in 1..400) if (!m.step(1f / 120f)) break
        fun go(depth: Int, high: Float): List<Pair<Float, Float>> { m.deep(depth); m.sized(300f, high); return List(60) { m.step(1f / 120f); m.depth to m.height } }
        val there = go(1, 400f)
        for ((d, h) in there) assertEquals("the size goes with the depth", 800f - 400f * d, h, 1.5f)
        assertEquals(1f, there.last().first, 0.01f)
        assertTrue("under a third of a second for nine tenths of it", there.indexOfFirst { it.first > 0.9f } < 40)
        val back = go(0, 800f)
        for ((a, b) in there.zip(back)) assertEquals("the way back is the way there", a.first, 1f - b.first, 0.01f)
        // turned round half way it goes on from where it is
        m.deep(1); m.sized(300f, 400f)
        repeat(8) { m.step(1f / 120f) }
        val half = m.depth
        m.deep(0); m.sized(300f, 800f); m.step(1f / 120f)
        assertTrue("from where it is: $half, ${m.depth}", kotlin.math.abs(m.depth - half) < 0.12f)
    }

    @Test
    @Config(qualifiers = "w914dp-h364dp-land-xxhdpi")
    fun landscape_video_spot_shrinks_and_never_overlaps_deck() {
        val ui = EditorPlayerUi()
        val slot = PlayerSlot(null, null)
        var showStrip by mutableStateOf(false)
        var deckTop = 0f
        var layerRect = androidx.compose.ui.geometry.Rect.Zero
        rule.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(start = 104.dp)) {
                        Box(Modifier.weight(0.5f).fillMaxHeight())
                        androidx.compose.foundation.layout.Column(
                            Modifier
                                .weight(0.5f)
                                .fillMaxHeight()
                                .padding(top = 6.dp, bottom = 8.dp, end = 12.dp),
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(5.dp)
                        ) {
                            VideoSpot(slot, ui, Modifier.fillMaxWidth().weight(1f))
                            androidx.compose.animation.AnimatedVisibility(true, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                                androidx.compose.foundation.layout.Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .onGloballyPositioned { deckTop = it.positionInRoot().y }
                                        .padding(vertical = 5.dp)
                                ) {
                                    Box(Modifier.fillMaxWidth().height(92.dp))
                                    androidx.compose.animation.AnimatedVisibility(showStrip, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                                        Box(Modifier.fillMaxWidth().height(34.dp))
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .layout { m, c ->
                                val r = ui.spot ?: androidx.compose.ui.geometry.Rect.Zero
                                layerRect = r
                                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(r.width.toInt().coerceAtLeast(0), r.height.toInt().coerceAtLeast(0)))
                                layout(c.maxWidth, c.maxHeight) { p.place(r.left.toInt(), r.top.toInt()) }
                            }
                    ) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        rule.waitForIdle()
        val spotBefore = ui.spot!!
        showStrip = true
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        val spotAfter = ui.spot!!
        assertTrue("VideoSpot moved/shrank when strip opened: before=$spotBefore after=$spotAfter", spotAfter != spotBefore)
        assertTrue("VideoLayer bottom (${layerRect.bottom}) must stay strictly above deck top ($deckTop)", layerRect.bottom <= deckTop - 1f)
    }

    @Test
    @Config(qualifiers = "w834dp-h390dp-land-xxhdpi")
    fun point_sync_via_other_empty_button_fits_in_landscape() {
        val vm = MainViewModel(rule.activity.application)
        vm.editor.previewForTest(
            "land_other",
            listOf(
                com.abdulrahman.hardsubocr.core.SubEntry(1_000, 2_500, "السطر الأول"),
                com.abdulrahman.hardsubocr.core.SubEntry(5_000, 6_500, "السطر الثاني")
            ),
            emptyList(),
            null
        )
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalChrome provides Chrome(top = 24.dp, bottom = 20.dp, start = 104.dp, wide = true, twoPane = true, short = true)
                ) {
                    PointSyncPage(vm = vm, slot = null, initialViaOther = true, onClose = {})
                }
            }
        }
        rule.waitForIdle()
        val bounds = rule.onNodeWithText("اختيار ملف ترجمة مرجعي").fetchSemanticsNode().boundsInRoot
        val density = rule.activity.resources.displayMetrics.density
        val heightDp = bounds.height / density
        assertTrue("CTA button text must remain comfortably visible in landscape (got ${heightDp}dp)", heightDp >= 14f)
        // Parent button container (clickable node) should be at least 44dp tall
        val parentBounds = rule.onNodeWithText("اختيار ملف ترجمة مرجعي").fetchSemanticsNode().parent?.boundsInRoot ?: bounds
        val parentHeightDp = parentBounds.height / density
        assertTrue("Reference subtitle CTA button must not squash in landscape (got ${parentHeightDp}dp)", parentHeightDp >= 44f)
    }

    @Test
    fun subtitle_editor_unlink_images_clears_folder_and_pics() {
        val ed = MainViewModel(rule.activity.application).editor
        val samplePic = EditorPic(1_000L, 2_500L, android.net.Uri.parse("content://sample/img1.jpg"), "0_00_01_000__0_00_02_500.jpg")
        val entry = com.abdulrahman.hardsubocr.core.SubEntry(1_000L, 2_500L, "اختبار")
        ed.previewForTest("pics_test", listOf(entry), listOf(samplePic), null)
        assertNotNull("picFor resolves before unlink", ed.picFor(entry))
        ed.unlinkImages()
        assertTrue("pics cleared after unlinkImages", ed.pics.isEmpty())
        assertTrue("imagesFolder cleared after unlinkImages", ed.imagesFolder == null)
        assertTrue("picsLoading cleared after unlinkImages", !ed.picsLoading)
        assertTrue("picFor returns null after unlinkImages", ed.picFor(entry) == null)
    }

    @Test
    fun the_glass_leaves_its_button_and_comes_back_without_a_jump() {
        val m = PopupMotion()
        val button = androidx.compose.ui.geometry.Rect(30f, 60f, 150f, 180f)
        val panel = androidx.compose.ui.geometry.Rect(30f, 60f, 930f, 1500f)
        m.sized(panel.width, panel.height)
        fun at() = m.shape(button, panel, 78f)
        assertEquals("it begins as the button itself", button, at().rect)
        assertEquals("round as it is", 60f, at().radius, 0.5f)
        m.go(1f)
        var last = at().rect
        var most = 0f
        var landed = 0
        for (k in 1..240) {
            val moves = m.step(1f / 120f)
            val now = at().rect
            // no edge goes further in one frame than a spring does: nothing jumps, from the first frame on
            for (d in listOf(now.left - last.left, now.top - last.top, now.right - last.right, now.bottom - last.bottom)) most = maxOf(most, kotlin.math.abs(d))
            last = now
            if (!moves) { landed = k; break }
        }
        assertTrue("it lands", landed in 30..150)
        assertTrue("in steps, none longer than a tenth of the way: $most", most < 1500f * 0.10f)
        assertEquals(panel.right, last.right, 1f); assertEquals(panel.bottom, last.bottom, 1f)
        assertEquals(1f, m.content, 1e-3f)
        // turned round half way it carries on from where it is
        m.go(0f)
        repeat(8) { m.step(1f / 120f) }
        val half = at().rect
        m.go(1f)
        m.step(1f / 120f)
        assertTrue("from where it is", kotlin.math.abs(at().rect.bottom - half.bottom) < 90f)
        m.go(0f)
        for (k in 1..240) if (!m.step(1f / 120f)) break
        assertTrue("back on the button", !m.up)
        assertEquals(button, at().rect)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun a_touch_beside_the_tools_puts_them_back_into_the_dots() {
        val open = mutableStateOf(false)
        toolsOn(EditorMenu(listOf(EditorTool(AppIcons.FileOpen, "فتح ترجمة") {}), listOf(EditorToolGroup("النص", listOf(EditorTool(AppIcons.Encoding, "الترميز") {})))), someLines(), wide = false, open = open)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onNodeWithText("الترميز").assertExists()
        rule.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.9f)); advanceEventTime(40); up() }
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        assertTrue("closed by a touch beside it", !open.value)
        rule.onNodeWithText("الترميز").assertDoesNotExist()
        // and the page under it can be touched again
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.waitForIdle()
        assertTrue(open.value)
    }

    /** On the emulator a second touch on the dots, while the glass was still on its way back to them, chose the tool that lay over them. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun on_its_way_back_the_glass_takes_no_touch_and_its_button_opens_it_again() {
        val open = mutableStateOf(false)
        var ran = 0
        toolsOn(EditorMenu(listOf(EditorTool(AppIcons.FileOpen, "فتح ترجمة") { ran++ }, EditorTool(AppIcons.Save, "حفظ باسم") { ran++ }, EditorTool(AppIcons.SelectLines, "تحديد أسطر") { ran++ }), listOf(EditorToolGroup("النص", listOf(EditorTool(AppIcons.Encoding, "الترميز") { ran++ })))), someLines(), wide = false, open = open)
        rule.waitForIdle()
        val dots = rule.onNodeWithContentDescription("الأدوات").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        // (the frame of the touch that shuts it, and the one in which it learns of it)
        for (wait in listOf(2, 5, 9)) {
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            repeat(wait) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
            assertTrue("it is on its way back", !open.value)
            rule.onRoot().performTouchInput { down(dots); advanceEventTime(30); up() }
            repeat(60) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
            assertEquals("nothing that lay there was chosen, $wait frames after", 0, ran)
            assertTrue("the button opened it again, $wait frames after", open.value)
            rule.onNodeWithText("الترميز").assertExists()
        }
        rule.mainClock.autoAdvance = true
    }

    /** Two quick touches on the dots open the tools: the second does not choose the one that has come to lie there. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun two_quick_touches_on_the_dots_only_open_the_tools() {
        val open = mutableStateOf(false)
        var ran = 0
        toolsOn(EditorMenu(listOf(EditorTool(AppIcons.FileOpen, "فتح ترجمة") { ran++ }, EditorTool(AppIcons.Save, "حفظ باسم") { ran++ }, EditorTool(AppIcons.SelectLines, "تحديد أسطر") { ran++ }), listOf(EditorToolGroup("النص", listOf(EditorTool(AppIcons.Encoding, "الترميز") { ran++ })))), someLines(), wide = false, open = open)
        rule.waitForIdle()
        val dots = rule.onNodeWithContentDescription("الأدوات").fetchSemanticsNode().boundsInRoot.center
        rule.mainClock.autoAdvance = false
        for (wait in listOf(3, 8, 14, 20)) {
            rule.onRoot().performTouchInput { down(dots); advanceEventTime(30); up() }
            repeat(wait) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
            assertTrue("open, $wait frames after", open.value)
            rule.onRoot().performTouchInput { down(dots); advanceEventTime(30); up() }
            repeat(60) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
            assertEquals("nothing was chosen, $wait frames after", 0, ran)
            assertTrue("and it stays open, $wait frames after", open.value)
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            repeat(80) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
            assertTrue(!open.value)
        }
        // once it is there, a touch on what lies there chooses it
        rule.onRoot().performTouchInput { down(dots); advanceEventTime(30); up() }
        repeat(60) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        rule.onRoot().performTouchInput { down(dots); advanceEventTime(30); up() }
        repeat(20) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        assertEquals(1, ran)
        rule.mainClock.autoAdvance = true
    }

    @Test
    @Config(qualifiers = "w834dp-h390dp-land-xxhdpi")
    fun editor_overview_pane_shows_smart_actions_not_image_link_in_landscape() {
        val vm = MainViewModel(rule.activity.application)
        vm.editor.previewForTest(
            "Susuz.Yaz.2026",
            listOf(
                com.abdulrahman.hardsubocr.core.SubEntry(1_000, 2_500, "أضنة في السبعينات"),
                com.abdulrahman.hardsubocr.core.SubEntry(5_000, 6_500, "أول من يجد جوزة قطن تفتحت")
            ),
            emptyList(),
            null
        )
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalChrome provides Chrome(top = 24.dp, bottom = 20.dp, start = 104.dp, wide = true, twoPane = true, short = true),
                    LocalTabShown provides true
                ) {
                    EditorTab(vm)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("فتح فيديو للمعاينة").assertExists()
        rule.onNodeWithText("مزامنة تلقائية").assertExists()
        rule.onNodeWithText("ربط مجلد الصور").assertDoesNotExist()
    }

    @Test
    fun glass_touch_active_covers_underdamped_undershoot_and_control_lens_stays_continuous() {
        val touch = GlassTouch()
        touch.buttonDown(Offset.Zero)
        repeat(15) { touch.step(1f / 60f, small = false) }
        touch.up()
        var sawNegative = false
        var activeDuringNegative = true
        repeat(120) {
            touch.step(1f / 60f, small = false)
            if (touch.press < -0.005f) {
                sawNegative = true
                if (!touch.active) activeDuringNegative = false
            }
        }
        assertTrue("Underdamped press spring has negative undershoot", sawNegative)
        assertTrue("GlassTouch.active stays true through negative undershoot", activeDuringNegative)
        assertTrue("GlassTouch eventually settles cleanly", !touch.active)

        val restOpt = controlLens(0f, 1f, 68f, frostAtRest = 1f)
        assertTrue("Resting controlLens preserves shadow without snapping", restOpt.shadow > 0.05f)
        assertTrue("Resting controlLens preserves rim light", restOpt.rim > 0.2f)
        assertTrue("Resting controlLens preserves bezel shine", restOpt.bezelShine > 0.2f)
    }

    @Test
    @Config(qualifiers = "w834dp-h390dp-land-xxhdpi")
    fun save_as_in_landscape_shows_all_three_formats_in_the_tools_glass() {
        val vm = someLines()
        val host = ShellOverlayHost()
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalShellOverlay provides host,
                    LocalChrome provides Chrome(top = 24.dp, bottom = 20.dp, start = 104.dp, wide = true, twoPane = true, short = true),
                    LocalTabShown provides true
                ) {
                    Box(Modifier.fillMaxSize()) {
                        EditorTab(vm)
                        for (one in host.kept) one()
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onNodeWithText("حفظ باسم").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        // all three stand in the screen, none under its edge
        val foot = rule.onRoot().fetchSemanticsNode().size.height
        for (f in listOf("SubRip", "Advanced Sub Station Alpha", "WebVTT")) {
            val b = rule.onNode(androidx.compose.ui.test.hasText(f, substring = true) and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNode().boundsInRoot
            assertTrue("$f at $b", b.height > 10f && b.bottom <= foot)
        }
        // back is the menu
        rule.onNodeWithContentDescription("رجوع").performClick()
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        rule.onNodeWithText("تحديد أسطر").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun a_glass_button_and_what_another_opens_respond_to_a_real_finger() {
        var clicks by mutableIntStateOf(0)
        var open by mutableStateOf(false)
        var picked = ""
        val host = ShellOverlayHost()
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalShellOverlay provides host,
                    LocalChrome provides Chrome(top = 24.dp, bottom = 102.dp, start = 0.dp, wide = false),
                    LocalTabShown provides true
                ) {
                    Box(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Column {
                            LiquidButton(onClick = { clicks++ }, material = GlassMaterial.Clear) { Text("زر") }
                            val a = rememberPopupAnchor()
                            PopupButton(a, "القائمة", { open = true }, Modifier.size(44.dp), face = DotsFace)
                            GlassPopup(open, a, { open = false }, PopupLook { 280.dp }) {
                                androidx.compose.foundation.layout.Column { for (t in listOf("أول", "ثانٍ")) PanelRow(EditorTool(AppIcons.Save, t)) { picked = t; open = false } }
                            }
                        }
                        for (one in host.kept) one()
                    }
                }
            }
        }
        rule.waitForIdle()
        val at = center("زر")
        rule.onRoot().performTouchInput { down(at); advanceEventTime(40); up() }
        rule.mainClock.advanceTimeBy(300)
        rule.waitForIdle()
        assertEquals("the button takes a finger's tap", 1, clicks)
        val dots = rule.onNodeWithContentDescription("القائمة").fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(dots); advanceEventTime(60); up() }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        val row = center("ثانٍ")
        rule.onRoot().performTouchInput { down(row); advanceEventTime(40); up() }
        rule.mainClock.advanceTimeBy(900)
        rule.waitForIdle()
        assertEquals("ثانٍ", picked)
        assertTrue(!open)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun cue_step_and_keep_duration_persist_across_nudges_and_cue_navigation() {
        val vm = MainViewModel(rule.activity.application)
        vm.editor.previewForTest(
            "episode",
            listOf(
                com.abdulrahman.hardsubocr.core.SubEntry(1_000, 3_000, "السطر الأول"),
                com.abdulrahman.hardsubocr.core.SubEntry(4_000, 6_000, "السطر الثاني")
            ),
            emptyList(),
            null
        )
        vm.editor.selected = 0
        val initialId0 = vm.editor.cues[0].id
        val initialId1 = vm.editor.cues[1].id

        rule.setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalChrome provides Chrome(top = 24.dp, bottom = 102.dp, start = 0.dp, wide = false),
                    LocalTabShown provides true
                ) {
                    EditorTab(vm)
                }
            }
        }
        rule.waitForIdle()

        // Pick 10 ms step & enable Keep Duration
        rule.onNodeWithText("10 م.ث").performClick()
        val keeps = rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasText("تثبيت المدة"))
        keeps.performClick()
        rule.waitForIdle()
        keeps.assertIsOn()

        // Nudge start + twice using Start's '+' button (must NOT reset step back to 100 ms or change cue.id)
        val more = rule.onNodeWithContentDescription("البداية: أكثر")
        more.performClick()
        rule.waitForIdle()
        assertEquals("cue 0 id preserved after 1st nudge", initialId0, vm.editor.cues[0].id)
        assertEquals("1st nudge used 10 ms", 1_010L, vm.editor.cues[0].e.startMs)
        assertEquals("duration kept at 2000 ms", 3_010L, vm.editor.cues[0].e.endMs)

        more.performClick()
        rule.waitForIdle()
        assertEquals("cue 0 id preserved after 2nd nudge", initialId0, vm.editor.cues[0].id)
        assertEquals("2nd nudge STILL used 10 ms (did not reset to 100 ms)", 1_020L, vm.editor.cues[0].e.startMs)
        assertEquals("duration still kept at 2000 ms", 3_020L, vm.editor.cues[0].e.endMs)
        keeps.assertIsOn()

        // Navigate to next cue: step (10 ms) & keepDuration must persist cleanly
        rule.onNodeWithContentDescription("السطر التالي").performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        assertEquals(1, vm.editor.selected)
        keeps.assertIsOn()
        more.performClick()
        rule.waitForIdle()
        assertEquals("cue 1 id preserved after nudge", initialId1, vm.editor.cues[1].id)
        assertEquals("cue 1 nudge inherited 10 ms step", 4_010L, vm.editor.cues[1].e.startMs)
        assertEquals("cue 1 duration kept at 2000 ms", 6_010L, vm.editor.cues[1].e.endMs)
    }

    @Test
    @Config(qualifiers = "w834dp-h390dp-land-xxhdpi")
    fun two_pane_landscape_cue_editor_action_dock_fits_without_bottom_clip() {
        val vm = MainViewModel(rule.activity.application)
        vm.editor.previewForTest(
            "episode",
            listOf(
                com.abdulrahman.hardsubocr.core.SubEntry(1_000, 2_500, "السطر الأول"),
                com.abdulrahman.hardsubocr.core.SubEntry(2_544, 3_544, "بالطبع هيا نبدأ...")
            ),
            emptyList(),
            null
        )
        vm.editor.selected = 1
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalChrome provides Chrome(top = 16.dp, bottom = 44.dp, start = 104.dp, wide = true, twoPane = true, short = true),
                    LocalTabShown provides true
                ) {
                    EditorTab(vm)
                }
            }
        }
        rule.waitForIdle()
        val rootBottom = rule.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        val mergeBounds = rule.onNodeWithText("دمج").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Action dock row must not be hard-clipped above viewport bottom (merge bottom=${mergeBounds.bottom}, root=$rootBottom)",
            mergeBounds.bottom <= rootBottom + 1f
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun process_log_renders_streaming_lines_cleanly() {
        var lines by mutableStateOf((1..8).map { k -> com.abdulrahman.hardsubocr.job.LogLine(k.toLong(), "🖼 00:00:0$k,000 → 00:00:0${k + 1},000 (1 إطار)") })
        rule.setContent {
            AppTheme { LogPanel({ lines }, LogFilter.ALL, {}, Modifier.fillMaxSize()) }
        }
        rule.waitForIdle()
        lines = listOf(com.abdulrahman.hardsubocr.job.LogLine(9L, "🖼 00:00:09,000 → 00:00:10,000 (1 إطار)")) + lines
        rule.waitForIdle()
        // 3.0.54: a row says when and what (LogText.kt), not the raw line
        rule.onNodeWithText(Words.clock(9_000, tenths = true)).assertExists()
        assertEquals(9, rule.onAllNodesWithText("صورة سطر • 1.0 ث • 1 إطار").fetchSemanticsNodes().size)
        rule.onNodeWithText("9 أسطر").assertExists()
    }

    /** 3.0.55: the log beside the dashboard keeps to its newest lines, and stays where it is once scrolled down to read. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun log_pane_follows_the_newest_lines_until_scrolled() {
        fun lines(top: Int) = (top downTo top - 80).map { k -> com.abdulrahman.hardsubocr.job.LogLine(k.toLong(), "✓ IMG_$k  ←  سطر رقم $k") }
        var shown by mutableStateOf(lines(100))
        rule.setContent { AppTheme { LogPanel({ shown }, LogFilter.ALL, {}, Modifier.fillMaxSize()) } }
        rule.waitForIdle()
        for (k in 101..140 step 3) { shown = lines(k); rule.waitForIdle() }
        rule.onNodeWithText("سطر رقم 139", substring = true).assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 1_500f) }
        rule.waitForIdle()
        val before = rule.onAllNodesWithText("سطر رقم 12", substring = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
        for (k in 142..150 step 2) { shown = lines(k); rule.waitForIdle() }
        val after = rule.onAllNodesWithText("سطر رقم 12", substring = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
        assertEquals("the lines being read stay where they are", before, after)
    }
}
