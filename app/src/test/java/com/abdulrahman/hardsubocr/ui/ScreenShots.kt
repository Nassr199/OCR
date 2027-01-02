package com.abdulrahman.hardsubocr.ui

import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.MultiReplace
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.JobOutput
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.LogLine
import com.abdulrahman.hardsubocr.job.Progress
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Every tab on a phone held upright, a phone on its side and a tablet, rendered by Robolectric's
 * native graphics (no device in the build loop). Pictures go to app/build/shots (workflow
 * "UI screenshots" publishes them). A job's states are shown with sample data; nothing runs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenShots {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val log = listOf(
        "✓ 0_12_04_310__0_12_06_120  ←  هوليا هي آخر همي الآن",
        "✓ 0_12_06_900__0_12_08_400  ←  - هوليا - ابتعدي يا جوليزار",
        "↻ 0_12_09_050__0_12_10_600  —  إعادة المحاولة بعد 4 ث (429)",
        "✓ 0_12_11_000__0_12_12_900  ←  هوليا. ساعدوني ماذا حدث؟",
        "♻ 0_12_13_200__0_12_15_000  ←  أريد أمي",
        "✓ 0_12_15_400__0_12_17_100  ←  بخير بخير أجل أنا بخير",
        "✖ 0_12_17_800__0_12_19_000  —  OpenRouter: انتهت مهلة الاتصال",
        "✓ 0_12_19_500__0_12_21_200  ←  هوليا. استيقظي"
    ).mapIndexed { i, t -> LogLine(100L - i, t) }

    /** Video «استخراج كامل», stage 2: every image is out, the engine reads them. */
    private val running = JobState.Running(
        Progress(
            title = "الحلقة 12", phase = "المرحلة 2 من 2 · قراءة النصوص بـ Gemini (gemini-3.5-flash-lite)", fraction = 0.77f,
            done = 418, total = 996, ok = 402, empty = 11, failed = 5, cached = 0, retries = 7,
            speed = 3.4, etaSec = 172.0, unitIndex = 0, unitCount = 1, decodeFraction = 1f, log = log,
            elapsedSec = 431.0, frames = 64410, framesPerSec = 238.0, subtitlesFound = 996, stage = 2
        )
    )

    /** Stage 1: the images are being extracted; reading starts when they are all out. */
    private val runningImages = JobState.Running(
        Progress(
            title = "الحلقة 12", phase = "المرحلة 1 من 2 · استخراج الصور 64% • 41230 إطار • 612 ترجمة", fraction = 0.38f,
            done = 0, total = 612, ok = 0, empty = 0, failed = 0, cached = 0, retries = 0,
            speed = 0.0, etaSec = 98.0, unitIndex = 0, unitCount = 1, decodeFraction = 0.64f,
            log = listOf(
                "🖼 00:12:11,000 → 00:12:12,900  (41 إطار)",
                "🖼 00:12:13,200 → 00:12:15,000  (38 إطار)",
                "🖼 00:12:15,400 → 00:12:17,100  (35 إطار)",
                "✓ Google Lens جاهز — المرحلة 1: استخراج صور الترجمة كلها، ثم المرحلة 2: قراءتها تلقائيًا"
            ).mapIndexed { i, t -> LogLine(10L - i, t) },
            elapsedSec = 175.0, frames = 41230, framesPerSec = 238.0, subtitlesFound = 612, stage = 1
        )
    )

    private val done = JobState.Done(
        outputs = listOf(
            JobOutput(
                "الحلقة 12", Uri.parse("content://sample/episode12.srt"),
                listOf(SubEntry(724310, 726120, "هوليا هي آخر همي الآن"), SubEntry(726900, 728400, "- هوليا\n- ابتعدي يا جوليزار")),
                savedIn = "Movies/Subtitles", folderForSave = null
            )
        ),
        stopped = false, elapsedSec = 412.0, summary = "اكتمل الاستخراج: 612 ترجمة"
    )

    /** «استخراج كامل» done: its images can be deleted from the result (3.0.14, «اسألني»). */
    private val doneImages = JobState.Done(
        outputs = listOf(
            JobOutput(
                "الحلقة 12", Uri.parse("content://sample/episode12.srt"),
                listOf(SubEntry(724310, 726120, "رون لديها الكثير من الأصدقاء الذكون"), SubEntry(726900, 728400, "ايه؟ أهاذا؟")),
                savedIn = "Movies/Subtitles", folderForSave = null,
                info = "صور الترجمة محفوظة في: \u2068Subtitles/الحلقة 12_RGBImages\u2069 (612 صورة)",
                images = listOf(com.abdulrahman.hardsubocr.data.FolderRef(Uri.parse("content://sample/tree"), "doc:rgb", "الحلقة 12_RGBImages")),
                imageCount = 612
            )
        ),
        stopped = false, elapsedSec = 412.0, summary = "اكتمل الاستخراج: 612 ترجمة"
    )

    private fun shot(
        name: String, tab: Tab, state: JobState = JobState.Idle, bgCard: Boolean = false, fontScale: Float = 1f,
        setup: ((MainViewModel) -> Unit)? = null,
        look: Pair<com.abdulrahman.hardsubocr.ui.theme.ThemeMode, com.abdulrahman.hardsubocr.ui.theme.Design>? = null,
        black: Boolean = false,
        bars: Boolean = false,
        before: (() -> Unit)? = null
    ) {
        JobManager.preview(state)
        // 3.0.26: the look of this picture (the Application keeps it between tests: put back after)
        com.abdulrahman.hardsubocr.ui.theme.Appearance.mode = look?.first ?: com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM
        com.abdulrahman.hardsubocr.ui.theme.Appearance.design = look?.second ?: com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE
        com.abdulrahman.hardsubocr.ui.theme.Appearance.black = black
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    // Robolectric keeps the first test's Application in the view-model factory, so the
                    // settings of this test's Application never reach it: set the view model itself.
                    // The first-run card about the screen off (3.0.13) only in its own pictures.
                    androidx.compose.runtime.remember(vm) {
                        vm.setBackgroundCardForTest(!bgCard)
                        // that shared Application also keeps what a test chose: Lens unless the test says
                        vm.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.LENS)
                        vm.s.logOpen = true
                        setup?.invoke(vm)
                        true
                    }
                    // the phone's text size (Settings → Display → Font size) as Compose sees it
                    AsSeen(fontScale) { Shell(vm, tab, onTab = {}, onOpenRoi = {}, onOpenEditor = {}) }
                }
            }
        }
        rule.waitForIdle()
        if (bars) phoneBars()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        if (before != null) {
            before()
            rule.waitForIdle()
        }
        val view = rule.activity.window.decorView
        val bmp = runCatching { hardwareShot(view) }.getOrElse {
            println("hardware capture failed for $name: $it — software drawing")
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b -> view.draw(android.graphics.Canvas(b)) }
        }
        val dir = File("build/shots").apply { mkdirs() }
        val whole = if (bars) barsOn(bmp) else bmp
        FileOutputStream(File(dir, "$name.png")).use { whole.compress(Bitmap.CompressFormat.PNG, 100, it) }
        everySize(name)
        JobManager.preview(JobState.Idle)
        com.abdulrahman.hardsubocr.ui.theme.Appearance.mode = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM
        com.abdulrahman.hardsubocr.ui.theme.Appearance.design = com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE
        com.abdulrahman.hardsubocr.ui.theme.Appearance.black = false
    }

    // ------------------------------------------------------------------ 3.0.57: no word cut, whatever the phone's display and text size

    /** How wide (dp) the screen is said to be, and the phone's text size: null as the test's own screen is. */
    private val size = androidx.compose.runtime.mutableStateOf<Pair<Int, Float>?>(null)

    /** [content] as a phone with another display size and text size lays it out: the same pixels, fewer or more dp. */
    @androidx.compose.runtime.Composable
    private fun AsSeen(fontScale: Float, content: @androidx.compose.runtime.Composable () -> Unit) {
        val d = androidx.compose.ui.platform.LocalDensity.current
        val c = androidx.compose.ui.platform.LocalConfiguration.current
        val s = size.value
        val density = if (s == null) d.density else c.screenWidthDp * d.density / s.first
        val config = androidx.compose.runtime.remember(s, c) {
            if (s == null) c else android.content.res.Configuration(c).apply {
                val k = s.first.toFloat() / c.screenWidthDp
                screenWidthDp = s.first; screenHeightDp = (c.screenHeightDp * k).toInt(); smallestScreenWidthDp = (c.smallestScreenWidthDp * k).toInt()
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density, d.fontScale * fontScale * (s?.second ?: 1f)),
            androidx.compose.ui.platform.LocalConfiguration provides config
        ) { content() }
    }

    /**
     * What is written on the screen and not seen whole: cut at its end or its foot, or a word of it broken over two lines. Names of
     * files are cut by design; they have a point in them, or a digit.
     */
    private fun cut(at: String) {
        val out = File("build/shots/cut.txt")
        val nodes = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
        for (n in nodes) {
            if (androidx.compose.ui.semantics.SemanticsProperties.EditableText in n.config) continue
            val all = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(all)
            for (r in all) {
                val t = r.layoutInput.text.text
                if (t.isBlank()) continue
                val broken = (0 until r.lineCount - 1).any { val e = r.getLineEnd(it, visibleEnd = false); e in 1 until t.length && t[e - 1].isLetter() && t[e].isLetter() }
                val m = r.multiParagraph
                val short = m.didExceedMaxLines || (0 until r.lineCount).any { r.isLineEllipsized(it) || r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 1.5f } || m.height > r.size.height + 2f || r.size.width > n.size.width + 1
                if (broken || short) out.appendText("${if (broken) "BROKEN" else "CUT"}\t$at\t${t.replace('\n', '⏎')}\t${r.size.width}/${n.size.width}\t${"%.1f".format(r.layoutInput.style.fontSize.value)}\n")
            }
        }
    }

    /** The same screen laid out as phones of other display sizes and text sizes would, and what is cut on each told in cut.txt. */
    private fun everySize(name: String) {
        cut("$name@own")
        if (System.getProperty("hsocr.sizes") != "1") return
        val c = rule.activity.resources.configuration
        val wide = c.screenWidthDp
        val sizes = when {
            wide < 500 -> listOf(320 to 1f, 360 to 1f, 384 to 1f, 405 to 1f, 405 to 1.15f, 393 to 1.3f, 411 to 1.5f, 477 to 1f)
            wide < 1000 -> listOf(720 to 1f, 800 to 1f, 834 to 1.15f, 891 to 1.3f, 1040 to 1f)
            else -> listOf(1024 to 1f, 1280 to 1.3f)
        }
        for (s in sizes) {
            rule.runOnUiThread { size.value = s }
            rule.mainClock.advanceTimeBy(600)
            rule.waitForIdle()
            cut("$name@${s.first}×${s.second}")
        }
        rule.runOnUiThread { size.value = null }
    }

    // ------------------------------------------------------------------ 3.0.55: under the phone's own bars

    private val statusBar = 40
    private val navBar = 24
    private fun px(dp: Int) = (dp * rule.activity.resources.displayMetrics.density).toInt()

    /** The app told of the phone's status bar and gesture bar, as a phone tells it. */
    private fun phoneBars() = rule.runOnUiThread {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false)
        @Suppress("DEPRECATION") rule.activity.window.run { statusBarColor = 0; navigationBarColor = 0 }
        val i = androidx.core.view.WindowInsetsCompat.Builder()
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, px(statusBar), 0, 0))
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, 0, px(navBar))).build()
        fun tell(v: android.view.View) { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(v, i); if (v is android.view.ViewGroup) for (k in 0 until v.childCount) tell(v.getChildAt(k)) }
        tell(rule.activity.window.decorView)
    }

    /** The clock and the battery drawn where the phone draws them: what the page does under them is seen. */
    private fun barsOn(b: Bitmap): Bitmap {
        val o = b.copy(Bitmap.Config.ARGB_8888, true)
        val c = android.graphics.Canvas(o)
        val light = b.getPixel(b.width / 2, 4).let { android.graphics.Color.luminance(it) } > 0.4f
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = if (light) 0xFF3A3D42.toInt() else 0xFFE8EAED.toInt(); textSize = px(14).toFloat(); isFakeBoldText = true }
        c.drawText("12:14", px(16).toFloat(), px(25).toFloat(), p)
        c.drawRoundRect(b.width - px(44).toFloat(), px(13).toFloat(), b.width - px(18).toFloat(), px(27).toFloat(), px(4).toFloat(), px(4).toFloat(), p)
        c.drawRoundRect(b.width / 2f - px(54), b.height - px(12).toFloat(), b.width / 2f + px(54), b.height - px(8).toFloat(), px(2).toFloat(), px(2).toFloat(), p.apply { alpha = 150 })
        return o
    }

    /** A finger pushes the page up by [dp] at [x] (of the width) and rests there. */
    private fun push(dp: Int, x: Float = 0.5f) {
        val root = rule.onAllNodes(androidx.compose.ui.test.isRoot())[0]
        root.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * x, height * 0.8f)) }
        val n = 24
        for (k in 1..n) root.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -px(dp + 18).toFloat() / n)) }
        root.performTouchInput { advanceEventTime(300); moveBy(androidx.compose.ui.geometry.Offset(0f, 0f)); advanceEventTime(300); up() }
        rule.mainClock.advanceTimeBy(800)
    }
    private val graphiteLight = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_110_settings_rest() = shot("phone_110_settings_rest", Tab.SETTINGS, look = graphiteLight, bars = true)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_111_settings_going_up() = shot("phone_111_settings_going_up", Tab.SETTINGS, look = graphiteLight, bars = true) { push(26) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_112_settings_scrolled() = shot("phone_112_settings_scrolled", Tab.SETTINGS, look = graphiteLight, bars = true) { push(150) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_113_settings_page_scrolled() = shot("phone_113_settings_page_scrolled", Tab.SETTINGS, bars = true) {
        rule.onAllNodesWithText("الفيديو")[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(1_500)
        push(120)
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_50_settings_scrolled() = shot("land_50_settings_scrolled", Tab.SETTINGS, look = graphiteLight, bars = true) { push(60, 0.2f); push(60, 0.66f) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_114_extract_scrolled() = shot("phone_114_extract_scrolled", Tab.EXTRACT, bars = true) { push(150) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_51_extract_scrolled() = shot("land_51_extract_scrolled", Tab.EXTRACT, look = graphiteLight, bars = true) { push(90, 0.2f); push(90, 0.66f) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_115_editor_scrolled() = shot("phone_115_editor_scrolled", Tab.EDITOR, look = graphiteLight, bars = true, setup = { openEditor(it, null) }) { push(120) }

    // 3.0.57: every page goes on to the top of the screen, upright and on its side
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_116_editor_start_scrolled() = shot("phone_116_editor_start_scrolled", Tab.EDITOR, bars = true) { push(210) }
    /** The clock over the brightest thing there is, a tinted button: dark, and light. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_118_clock_over_a_button() = shot("phone_118_clock_over_a_button", Tab.EDITOR, bars = true) { push(243) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_118b_clock_over_a_button_light() = shot("phone_118b_clock_over_a_button_light", Tab.EDITOR, look = graphiteLight, bars = true) { push(243) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_117_editor_dark_scrolled() = shot("phone_117_editor_dark_scrolled", Tab.EDITOR, bars = true, setup = { openEditor(it, null) }) { push(170) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_52_editor_scrolled() = shot("land_52_editor_scrolled", Tab.EDITOR, bars = true, setup = { openEditor(it, 3) }) { push(110, 0.72f) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_53_editor_start_scrolled() = shot("land_53_editor_start_scrolled", Tab.EDITOR, bars = true) { push(110, 0.2f); push(110, 0.66f) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_64_editor_scrolled() = shot("tablet_64_editor_scrolled", Tab.EDITOR, bars = true, setup = { openEditor(it, 3) }) { push(90, 0.72f) }

    // ------------------------------------------------------------------ 3.0.26: the editor, the looks, the RTL fix

    /** A subtitle picture as the extraction writes it: the subtitle area, white letters outlined in black. */
    private fun stripOf(lines: List<String>, shade: Int): Bitmap {
        val w = 1254; val h = 214
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            android.graphics.Color.rgb(64 + shade, 80, 96), android.graphics.Color.rgb(150, 118 - shade / 2, 92), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = android.graphics.Color.rgb(40, 34, 36)
        c.drawCircle(w * 0.2f, h * 0.2f, h * 0.5f, p)
        p.textAlign = android.graphics.Paint.Align.CENTER
        p.textSize = 54f
        lines.forEachIndexed { k, line ->
            val y = h * (if (lines.size == 1) 0.62f else 0.42f + 0.36f * k)
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 7f; p.color = android.graphics.Color.BLACK
            c.drawText(line, w / 2f, y, p)
            p.style = android.graphics.Paint.Style.FILL; p.color = android.graphics.Color.WHITE
            c.drawText(line, w / 2f, y, p)
        }
        return b
    }

    private val editorEntries = listOf(
        SubEntry(724310, 726120, "هوليا هي آخر همي الآن"),
        SubEntry(726900, 728400, "- هوليا\n- ابتعدي يا جوليزار"),
        SubEntry(729050, 729250, "Kurbanoğlu"),
        SubEntry(731000, 732900, "هوليا. ساعدوني\nماذا حدث؟"),
        SubEntry(733200, 735000, "أريد أمي"),
        SubEntry(735400, 737100, "بخير بخير أجل أنا بخير"),
        SubEntry(737800, 739000, "أبي"),
        SubEntry(739500, 741200, "هوليا. استيقظي")
    )

    private fun openEditor(vm: MainViewModel, select: Int?) {
        val pics = editorEntries.mapIndexed { k, e ->
            val uri = Uri.parse("content://sample/pic/$k")
            val lines = if (k == 2) listOf("Kurbanoğlu") else if (k == 3) listOf("هوليا. ساعدوني", "ماذا حدث؟") else e.text.split("\n")
            PictureLoader.fixed[uri] = stripOf(lines, k * 9).asImageBitmap()
            // the picture of the third cue was read wrong: the reading has the credit's name
            EditorPic(e.startMs, e.endMs, uri, com.abdulrahman.hardsubocr.core.Timestamps.vsfName(e.startMs, e.endMs))
        }
        vm.editor.previewForTest("الحلقة 12", editorEntries, pics, select)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_18_editor_start() = shot("phone_18_editor_start", Tab.EDITOR, doneImages)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_19_editor() = shot("phone_19_editor", Tab.EDITOR, setup = { openEditor(it, null) })
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_20_editor_cue() = shot("phone_20_editor_cue", Tab.EDITOR, setup = { openEditor(it, 1) })
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_21_editor_light() = shot("phone_21_editor_light", Tab.EDITOR, setup = { openEditor(it, null) })
    @Test @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi") fun phone_22_editor_small_review() = shot("phone_22_editor_small_review", Tab.EDITOR, setup = { openEditor(it, null) }) {
        rule.onNodeWithText("للمراجعة 1").performClick()
        rule.mainClock.advanceTimeBy(1_000)
    }
    /** A line reversed by hand (Subtitle Edit's «Reverse RTL start/end»): the dashes at the other end, the player's view right. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_30_editor_reverse_line() =
        shot("phone_30_editor_reverse_line", Tab.EDITOR, setup = { openEditor(it, 1); it.editor.rtlTool(1, RtlTool.REVERSE) })
    // ------------------------------------------------------------------ 3.0.36: the editor's menus, find & replace, direction, sync

    private fun openMenu() {
        rule.onNodeWithContentDescription("الأدوات").performClick()
        rule.mainClock.advanceTimeBy(800)
    }

    /** «Right-to-left mode» on (off by default): an Arabic line laid out for an Arabic reader. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_59_editor_rtl_mode() =
        shot("phone_59_editor_rtl_mode", Tab.EDITOR, setup = { openEditor(it, null); it.editor.rtlMode = true })

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_54_editor_menu() =
        shot("phone_54_editor_menu", Tab.EDITOR, setup = { openEditor(it, null) }) { openMenu() }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_55_editor_find_replace() =
        shot("phone_55_editor_find_replace", Tab.EDITOR, setup = { openEditor(it, null) }) {
            rule.onAllNodesWithContentDescription("بحث واستبدال")[0].performClick()
            rule.mainClock.advanceTimeBy(1_000)
        }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_56_editor_direction() =
        shot("phone_56_editor_direction", Tab.EDITOR, setup = { openEditor(it, 1) }) {
            openMenu()
            rule.onNodeWithText("اتجاه النص").performClick()
            rule.mainClock.advanceTimeBy(1_000)
        }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_57_editor_sync() =
        shot("phone_57_editor_sync", Tab.EDITOR, setup = { openEditor(it, 1) }) {
            openMenu()
            tool("إزاحة التوقيت")
            tool("السرعة والمدة")
        }

    // 3.0.57: the tools in the glass their button grows into
    private fun tool(name: String) { rule.onAllNodesWithText(name).onLast().performClick(); rule.mainClock.advanceTimeBy(1_200) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_130_tools_shift() = shot("phone_130_tools_shift", Tab.EDITOR, setup = { openEditor(it, null) }, bars = true) { openMenu(); tool("إزاحة التوقيت"); rule.onNodeWithText("تأخير").performClick() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_131_tools_light() = shot("phone_131_tools_light", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, 1) }, bars = true) { openMenu() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_132_tools_encodings() = shot("phone_132_tools_encodings", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, null) }, bars = true) { openMenu(); tool("الترميز"); tool("ترميز آخر") }
    @Test @Config(qualifiers = "w360dp-h640dp-port-night-xhdpi") fun phone_133_tools_small() = shot("phone_133_tools_small", Tab.EDITOR, setup = { openEditor(it, null) }, bars = true) { openMenu() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_30_tools() = shot("land_30_tools", Tab.EDITOR, setup = { openEditor(it, 3) }, bars = true) { openMenu() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_31_tools_shift() = shot("land_31_tools_shift", Tab.EDITOR, setup = { openEditor(it, 3) }, bars = true) { openMenu(); tool("إزاحة التوقيت") }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_33_tools_encoding() = shot("land_33_tools_encoding", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, 3) }, bars = true) { openMenu(); tool("الترميز") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_60_tools() = shot("tablet_60_tools", Tab.EDITOR, setup = { openEditor(it, 1) }) { openMenu() }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_61_tools_direction() = shot("tablet_61_tools_direction", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, 1) }) { rule.onAllNodesWithText("اتجاه النص").onFirst().performClick(); rule.mainClock.advanceTimeBy(1_200) }
    /** From the finger's touch on the dots to the panel at rest, every other frame of a 60 Hz screen; and back. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_134_tools_opening() = shot("phone_134_tools_opening", Tab.EDITOR, setup = { openEditor(it, null) }) {
        filmstrip("phone_134_strip_open", 14, 32) { rule.onNodeWithContentDescription("الأدوات").performTouchInput { down(center); advanceEventTime(60); up() } }
        rule.mainClock.advanceTimeBy(800)
        filmstrip("phone_135_strip_close", 12, 32) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
    }

    /** From the menu into a small tool and back: the glass goes over to its new size while what is on it changes. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_138_small_tool() = shot("phone_138_small_tool", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, null) }) {
        openMenu()
        filmstrip("phone_138_strip_a_in", 14, 48) { rule.onAllNodesWithText("إزاحة التوقيت").onLast().performClick() }
        rule.mainClock.advanceTimeBy(800)
        filmstrip("phone_138_strip_b_back", 14, 48) { rule.onNodeWithContentDescription("رجوع").performClick() }
    }

    // 3.0.58: the row that is touched becomes the tool's heading, and the heading that row again; from the top of the list, from its foot, on a phone on its side
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_139_small_tool_far() = shot("phone_139_small_tool_far", Tab.EDITOR, setup = { openEditor(it, null) }) {
        openMenu()
        filmstrip("phone_139_strip_a_in", 12, 32) { rule.onAllNodesWithText("الترميز").onLast().performClick() }
        rule.mainClock.advanceTimeBy(800)
        filmstrip("phone_139_strip_b_back", 12, 32) { rule.onNodeWithContentDescription("رجوع").performClick() }
        rule.mainClock.advanceTimeBy(800)
        filmstrip("phone_139_strip_c_quick", 12, 32) { rule.onAllNodesWithText("حفظ باسم").onLast().performClick() }
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_37_small_tool() = shot("land_37_small_tool", Tab.EDITOR, setup = { openEditor(it, 3) }) {
        openMenu()
        filmstrip("land_37_strip_a_in", 10, 32) { rule.onAllNodesWithText("إزاحة التوقيت").onLast().performClick() }
        rule.mainClock.advanceTimeBy(800)
        filmstrip("land_37_strip_b_back", 10, 32) { rule.onNodeWithContentDescription("رجوع").performClick() }
    }
    /** A tool with a page of its own: it comes over the open panel, and the panel is there as it was when it has gone. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_140_page_over_the_tools() = shot("phone_140_page_over_the_tools", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, null) }) {
        openMenu()
        filmstrip("phone_140_strip_a_in", 12, 48) { rule.onAllNodesWithText("استبدال متعدد").onLast().performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_140_strip_b_back", 12, 48) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_38_page_over_the_tools() = shot("land_38_page_over_the_tools", Tab.EDITOR, setup = { openEditor(it, 3) }) {
        openMenu()
        filmstrip("land_38_strip_a_in", 10, 48) { rule.onAllNodesWithText("مزامنة تلقائية").onLast().performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("land_38_strip_b_back", 10, 48) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
    }

    // 3.0.58: the find bar: two rows of one height, one where there is the width; how to match and the last searches in its glass
    private fun openFind(options: Boolean = false, text: String? = null) {
        rule.onAllNodesWithContentDescription("بحث واستبدال")[0].performClick()
        rule.mainClock.advanceTimeBy(1_000)
        if (text != null) { rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput(text); rule.onNodeWithContentDescription("التالي").performClick(); rule.mainClock.advanceTimeBy(800) }
        if (options) { rule.onNodeWithContentDescription("خيارات البحث").performClick(); rule.mainClock.advanceTimeBy(1_200) }
    }
    private fun matching(vm: MainViewModel, whole: Boolean = false, case: Boolean = false) {
        vm.s.findWholeWord = whole
        vm.s.findMode = if (case) com.abdulrahman.hardsubocr.core.FindReplace.Mode.CaseSensitive else com.abdulrahman.hardsubocr.core.FindReplace.Mode.CaseInsensitive
    }
    private val searched = listOf("ابتعدي", "Kurbanoğlu", "هوليا", "؟")
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_141_find_light() = shot("phone_141_find_light", Tab.EDITOR, look = graphiteLight, setup = { matching(it); openEditor(it, null) }, bars = true) { openFind() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_142_find_options() = shot("phone_142_find_options", Tab.EDITOR, look = graphiteLight, setup = { matching(it); it.s.findHistory = searched; openEditor(it, null) }, bars = true) { openFind(options = true) }
    @Test @Config(qualifiers = "w360dp-h640dp-port-night-xhdpi") fun phone_143_find_small() = shot("phone_143_find_small", Tab.EDITOR, setup = { matching(it, whole = true, case = true); openEditor(it, null) }, bars = true) { openFind(text = "هوليا") }
    /** Everything large on a narrow screen: nothing in the bar is cut, and its two columns are two columns. */
    @Test @Config(qualifiers = "w320dp-h640dp-port-notnight-xhdpi") fun phone_145_find_narrow() = shot("phone_145_find_narrow", Tab.EDITOR, look = graphiteLight, setup = { matching(it, whole = true); openEditor(it, null) }, bars = true) { openFind(text = "هوليا") }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_39_find() = shot("land_39_find", Tab.EDITOR, setup = { matching(it); openEditor(it, 3) }, bars = true) { openFind(text = "هوليا") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_66_find() = shot("tablet_66_find", Tab.EDITOR, look = graphiteLight, setup = { matching(it); it.s.findHistory = searched; openEditor(it, 1) }) { openFind(options = true, text = "هوليا") }

    /** The same on a phone on its side and on a tablet: out of the dots, and out of a row of the tablet's own card. */
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_35_tools_opening() = shot("land_35_tools_opening", Tab.EDITOR, setup = { openEditor(it, 3) }) {
        filmstrip("land_35_strip_open", 12, 32) { rule.onNodeWithContentDescription("الأدوات").performTouchInput { down(center); advanceEventTime(60); up() } }
        rule.mainClock.advanceTimeBy(800)
        filmstrip("land_36_strip_close", 12, 32) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_62_tools_opening() = shot("tablet_62_tools_opening", Tab.EDITOR, setup = { openEditor(it, 1) }) {
        filmstrip("tablet_62_strip_open", 12, 32) { rule.onNodeWithContentDescription("الأدوات").performTouchInput { down(center); advanceEventTime(60); up() } }
        rule.mainClock.advanceTimeBy(800)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(1_200)
        filmstrip("tablet_63_strip_row", 12, 32) { rule.onAllNodesWithText("إزاحة التوقيت").onFirst().performTouchInput { down(center); advanceEventTime(60); up() } }
    }

    // ------------------------------------------------------------------ 3.0.57: from line to line

    private fun arrow(next: Boolean) = rule.onNodeWithContentDescription(if (next) "السطر التالي" else "السطر السابق")
    /** A line opened out of its card, gone from line to line and shut again, frame by frame. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_136_line_to_line() = shot("phone_136_line_to_line", Tab.EDITOR, setup = { openEditor(it, null) }) {
        filmstrip("phone_136_strip_a_open", 11, 32) { rule.onNodeWithText("Kurbanoğlu").performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_136_strip_b_next", 11, 32) { arrow(true).performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_136_strip_c_back", 11, 32) { arrow(false).performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_136_strip_d_shut", 11, 32) { rule.onNodeWithContentDescription("إغلاق السطر").performClick() }
    }
    /** The open line in the middle of the screen, with cards over it and under it. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_137_line_to_line_midway() = shot("phone_137_line_to_line_midway", Tab.EDITOR, look = graphiteLight, setup = { openEditor(it, 2) }) {
        rule.onNodeWithContentDescription("السطر 3 من 8").performTouchInput { swipe(center, center.copy(y = center.y + 420f), 300) }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_137_strip_a_next", 11, 32) { arrow(true).performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_137_strip_b_back", 11, 32) { arrow(false).performClick() }
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_34_line_to_line() = shot("land_34_line_to_line", Tab.EDITOR, setup = { openEditor(it, 3) }) {
        filmstrip("land_34_strip_a_next", 9, 32) { arrow(true).performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("land_34_strip_b_back", 9, 32) { arrow(false).performClick() }
    }

    /** Where things are on the screen (px), frame by frame of a movement: what goes one way never turns back on the way, not by a point. */
    private fun ways(name: String, frames: Int = 60, act: () -> Unit): Map<String, List<Float>> {
        rule.mainClock.autoAdvance = false
        val out = java.util.TreeMap<String, MutableList<Float>>()
        fun look(k: Int) {
            val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
            val seen = HashSet<String>()
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                val c = n.config
                val t = c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull() ?: c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text?.let { "field" } ?: c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.firstOrNull()?.text
                if (t != null && seen.add(t)) out.getOrPut(t) { MutableList(k) { Float.NaN } }.add(n.positionInRoot.y)
                n.children.forEach(::walk)
            }
            walk(root)
            for (l in out.values) while (l.size <= k) l.add(Float.NaN)
        }
        look(0)
        act()
        for (k in 1..frames) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(); look(k) }
        rule.mainClock.autoAdvance = true
        File("build/shots").mkdirs()
        File("build/shots/$name.txt").writeText(out.entries.joinToString("\n") { (k, v) -> k.replace('\n', ' ').take(40) + "\t" + v.joinToString(" ") { if (it.isNaN()) "-" else "%.2f".format(java.util.Locale.US, it) } })
        return out
    }
    /** Its words on their way into the field, and out of it: in the app's own letters the points under a last ي are there all the way. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_190_words_on_their_way() = shot("phone_190_words_on_their_way", Tab.EDITOR, look = graphiteLight, setup = { vm ->
        openEditor(vm, null)
        vm.editor.setText(2, "..أنا ساسكي، أناشدك"); vm.editor.setText(3, "أريد أن أعود إلى قريتي\nوأرى أمي وأخي")
    }) {
        filmstrip("phone_190_strip_a_open", 12, 32) { rule.onNodeWithText("..أنا ساسكي، أناشدك").performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_190_strip_b_shut", 12, 32) { rule.onNodeWithContentDescription("إغلاق السطر").performClick() }
        rule.mainClock.advanceTimeBy(900)
        filmstrip("phone_190_strip_c_two", 12, 32) { rule.onNodeWithText("أريد أن أعود إلى قريتي\nوأرى أمي وأخي").performClick() }
        rule.mainClock.advanceTimeBy(900)
    }
    /** A file shut: its page goes as it was, and the start page comes. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_195_file_shut() = assShot("phone_195_file_shut", text = tagged) { vm ->
        filmstrip("phone_195_strip_shut", 12, 16) { rule.onNodeWithContentDescription("إغلاق الملف").performClick(); if (vm.editor.dirty) { rule.mainClock.advanceTimeBy(600); rule.onNodeWithText("إغلاق دون حفظ").performClick() } }
        rule.mainClock.advanceTimeBy(900); check(!vm.editor.open && vm.editor.cues.isEmpty() && vm.editor.video == null && vm.editor.head == null && !vm.editor.canUndo)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun ways_of_a_line() = shot("ways_of_a_line", Tab.EDITOR, setup = { openEditor(it, null) }) {
        rule.onRoot().performTouchInput { swipe(Offset(centerX, centerY + 300f), Offset(centerX, centerY), 400) }
        rule.mainClock.advanceTimeBy(1_500)
        fun oneWay(what: String, w: Map<String, List<Float>>, vararg lines: String) {
            for (l in lines) {
                val y = w[l]?.filterNot { it.isNaN() } ?: continue
                val way = if (y.last() >= y.first()) 1 else -1
                val back = y.zipWithNext { a, b -> (b - a) * way }.withIndex().filter { it.value < -0.01f }
                org.junit.Assert.assertTrue("$what: «$l» turned back at $back", back.isEmpty())
            }
        }
        val others = arrayOf("هوليا. ساعدوني\nماذا حدث؟", "أريد أمي", "بخير بخير أجل أنا بخير", "- هوليا\n- ابتعدي يا جوليزار")
        oneWay("open", ways("ways_open") { rule.onNodeWithText("Kurbanoğlu").performClick() }, *others, "صورة السطر", "10 م.ث")
        oneWay("next", ways("ways_next") { arrow(true).performClick() }, others[1], others[2], others[3])
        oneWay("shut", ways("ways_shut") { rule.onNodeWithContentDescription("إغلاق السطر").performClick() }, *others, "صورة السطر")
        oneWay("again", ways("ways_again") { rule.onAllNodesWithText("أريد أمي").onFirst().performClick() }, others[0], others[2], "صورة السطر")
        // one under it is touched while it is open, and one over it
        rule.onRoot().performTouchInput { swipe(Offset(centerX, centerY + 500f), Offset(centerX, centerY), 400) }
        rule.mainClock.advanceTimeBy(1_500)
        oneWay("other", ways("ways_other") { rule.onAllNodesWithText("بخير بخير أجل أنا بخير").onFirst().performClick() }, "أبي", "هوليا. استيقظي")
        oneWay("other shut", ways("ways_other_shut") { rule.onNodeWithContentDescription("إغلاق السطر").performClick() }, "أبي", "هوليا. استيقظي", "صورة السطر", "بخير بخير أجل أنا بخير")
    }

    /** 3.0.55: a page of the editor's tools scrolled part of the way: it fades under its title, and is not cut along a line. */
    private fun drawnUp(by: Float = 0.17f) {
        rule.onRoot().performTouchInput { swipe(Offset(centerX, centerY + height * by / 2), Offset(centerX, centerY - height * by / 2), 900) }
        rule.mainClock.advanceTimeBy(2_000)
    }
    @Test @Config(qualifiers = "w360dp-h640dp-port-notnight-xxhdpi") fun phone_57b_editor_sync_scrolled() =
        shot("phone_57b_editor_sync_scrolled", Tab.EDITOR, setup = { openEditor(it, 1) }) {
            openMenu()
            tool("إزاحة التوقيت")
            tool("السرعة والمدة")
            rule.onNodeWithText("الإزاحة").performClick()
            rule.mainClock.advanceTimeBy(1_000)
            drawnUp()
        }
    @Test @Config(qualifiers = "w360dp-h640dp-port-notnight-xxhdpi") fun phone_40b_multiple_replace_scrolled() =
        shot("phone_40b_multiple_replace_scrolled", Tab.EDITOR, setup = { openReplaceSample(it) }) {
            rule.onNodeWithContentDescription("الأدوات").performClick()
            rule.mainClock.advanceTimeBy(500)
            rule.onNodeWithText("استبدال متعدد").performClick()
            rule.mainClock.advanceTimeBy(1_500)
            drawnUp()
        }

    // ------------------------------------------------------------------ 3.0.54: automatic synchronization

    /** A conversation made up here, in two languages, and the two files it is in. */
    private val talk = listOf(
        "لم أتوقع أن أجدك في المحطة القديمة" to "I didn't expect to find you at the old station.", "جئت أبحث عن الدفتر" to "I came looking for the notebook.",
        "أي دفتر؟" to "Which notebook?", "الذي تركه أبي قبل السفر" to "The one my father left before the trip.", "مرّت 12 سنة على ذلك" to "That was 12 years ago.",
        "أعرف، لكن الخزانة رقم 47 ما زالت مغلقة" to "I know, but locker 47 is still closed.", "ومن معه المفتاح؟" to "And who has the key?", "الحارس، السيد سامر" to "The guard, Mr. Samer.",
        "لن يعطيه لأحد" to "He won't give it to anyone.", "سيعطيه لي أنا" to "He'll give it to me.", "لماذا أنت واثقة هكذا؟" to "Why are you so sure?", "لأنه كتب اسمي على البطاقة" to "Because he wrote my name on the tag.",
        "انتظري، سمعت خطوات" to "Wait, I heard footsteps.", "هذا القطار الأخير فقط" to "It's only the last train.", "لا، القطار الأخير غادر عند 11:20" to "No, the last train left at 11:20.", "إذًا لنذهب الآن" to "Then let's go now.",
        "هل أحضرت المصباح؟" to "Did you bring the lamp?", "نعم، والبطاريات أيضًا" to "Yes, and the batteries too.", "انتبهي للدرج، فيه كسر" to "Mind the stairs, one is broken.", "شكرًا، رأيته" to "Thanks, I saw it."
    )

    private fun reference(): List<SubEntry> {
        val r = kotlin.random.Random(12)
        var t = 31_000L
        return List(330) { k ->
            t += if (k % 23 == 0) 14_000L + r.nextInt(16_000) else 120L + r.nextInt(1_900)
            val text = talk[(k * 7 + k / 20) % talk.size].second
            val long = 900L + text.length * 52L + r.nextInt(500)
            SubEntry(t, t + long, text).also { t += long }
        }
    }

    /** The Arabic file, timed for another copy: 25 frames a second, two scenes apart, and a few lines of its own. */
    private fun arabicOf(ref: List<SubEntry>, cuts: Boolean = true): List<SubEntry> {
        val r = kotlin.random.Random(5)
        fun at(ms: Long, k: Int): Long = ((ms - 12_350L - if (!cuts) 0L else if (k >= 210) 131_400L else if (k >= 118) 74_200L else 0L) * 23.976 / 25.0).toLong()
        val out = ArrayList<SubEntry>()
        ref.forEachIndexed { k, e ->
            if (cuts && (k in 118 until 131 || k in 210 until 222)) return@forEachIndexed
            val j = if (r.nextInt(3) == 0) r.nextInt(-140, 140) else 0
            out.add(SubEntry(at(e.startMs + j, k), at(e.endMs + j + r.nextInt(-90, 90), k), talk[(k * 7 + k / 20) % talk.size].first))
        }
        return out.filter { it.startMs >= 0 }
    }

    private fun srtOf(list: List<SubEntry>) = list.withIndex().joinToString("\n") { (k, e) -> "${k + 1}\n${com.abdulrahman.hardsubocr.core.Timestamps.srt(e.startMs)} --> ${com.abdulrahman.hardsubocr.core.Timestamps.srt(e.endMs)}\n${e.text}\n" }

    private fun syncShot(name: String, look: Pair<com.abdulrahman.hardsubocr.ui.theme.ThemeMode, com.abdulrahman.hardsubocr.ui.theme.Design>? = null, mine: (List<SubEntry>) -> List<SubEntry> = { arabicOf(it) }, then: (AutoSyncModel) -> Unit = {}) {
        lateinit var vm: MainViewModel
        val ref = reference()
        shot(name, Tab.EDITOR, look = look, setup = { v -> vm = v; v.editor.openBytesForTest("الحلقة 12.srt", srtOf(mine(ref)).toByteArray()) }) {
            rule.runOnUiThread { vm.syncOnOpen = true }
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_200)
            then(vm.autoSync)
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_500)
        }
    }

    private fun matched(m: AutoSyncModel, name: String = "Episode 12.en.srt", ref: List<SubEntry> = reference(), run: () -> Unit = { m.useLines(name, ref) }) {
        org.junit.Assume.assumeTrue("the native library is not here", com.abdulrahman.hardsubocr.core.RustSync.usable)
        rule.runOnUiThread { run() }
        // the matching runs in the background; what it posts to the main thread is let through
        val until = System.currentTimeMillis() + 30_000
        while (m.result == null && m.error == null && System.currentTimeMillis() < until) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(70, java.util.concurrent.TimeUnit.MILLISECONDS)
            Thread.sleep(15)
        }
        org.junit.Assert.assertNotNull(m.error, m.result)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_100_autosync_start() = syncShot("phone_100_autosync_start")
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_101_autosync_found() = syncShot("phone_101_autosync_found") { matched(it) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_40_autosync_found() = syncShot("land_40_autosync_found") { matched(it) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_40_autosync_found() = syncShot("tablet_40_autosync_found") { matched(it) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_41_autosync_start() = syncShot("tablet_41_autosync_start")

    private fun stream(i: Int, kind: com.abdulrahman.hardsubocr.core.Film.Kind, codec: String, language: String, title: String = "", channels: Int = 0, default: Boolean = false, forced: Boolean = false) =
        com.abdulrahman.hardsubocr.core.Film.Track(i, kind, codec, language, title, channels, default, forced, false, false)
    private val streams = listOf(
        stream(1, com.abdulrahman.hardsubocr.core.Film.Kind.SOUND, "aac", "tur", channels = 2, default = true), stream(2, com.abdulrahman.hardsubocr.core.Film.Kind.SOUND, "ac3", "eng", "English 5.1", channels = 6),
        stream(3, com.abdulrahman.hardsubocr.core.Film.Kind.WRITTEN, "subrip", "eng", default = true), stream(4, com.abdulrahman.hardsubocr.core.Film.Kind.WRITTEN, "ass", "eng", "Signs", forced = true),
        stream(5, com.abdulrahman.hardsubocr.core.Film.Kind.PICTURES, "hdmv_pgs_subtitle", "fra")
    )

    /** What the ear would have heard of the conversation: speech where its lines are, silence between them. */
    private fun said(ref: List<SubEntry>) = ByteArray((ref.last().endMs / 32 + 400).toInt()).also { b ->
        for (e in ref) for (k in (e.startMs / 32).toInt()..((e.endMs - 260) / 32).toInt()) b[k] = 236.toByte()
    }

    /** Another film's subtitle: nothing in it goes with this one. */
    private fun other(): List<SubEntry> {
        val r = kotlin.random.Random(77); var t = 12_000L
        return List(260) { val d = 900L + r.nextInt(3_100); t += 300L + r.nextInt(if (it % 17 == 0) 60_000 else 3_800); SubEntry(t, t + d, "Line").also { t += d } }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_102_autosync_none() = syncShot("phone_102_autosync_none") { matched(it, "Another film.srt", other()) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_103_autosync_tracks() =
        syncShot("phone_103_autosync_tracks") { m -> rule.runOnUiThread { m.previewForTest(SyncBy.TRACK, "الحلقة 12.mkv", streams, null, null) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_104_autosync_listening() =
        syncShot("phone_104_autosync_listening") { m -> rule.runOnUiThread { m.previewForTest(SyncBy.SOUND, "الحلقة 12.mkv", streams, 1, AutoSyncModel.Stage.LISTEN, 0.42f) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_105_autosync_sound() =
        syncShot("phone_105_autosync_sound") { m -> matched(m) { m.previewForTest(SyncBy.SOUND, "الحلقة 12.mkv", streams, 1, null, said = said(reference())) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_106_autosync_applied_light() =
        syncShot("phone_106_autosync_applied_light", mine = { arabicOf(it, cuts = false) }) { m -> matched(m); rule.runOnUiThread { m.apply() } }
    @Test @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi") fun phone_107_autosync_small() = syncShot("phone_107_autosync_small") { matched(it) }
    @Test @Config(qualifiers = "w834dp-h380dp-land-night-xxhdpi") fun land_41_autosync_834() = syncShot("land_41_autosync_834") { matched(it) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_42_autosync_sound_light() =
        syncShot("tablet_42_autosync_sound_light") { m -> matched(m) { m.previewForTest(SyncBy.SOUND, "الحلقة 12.mkv", streams, 1, null, said = said(reference())) } }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_13_editor_start() = shot("tablet_13_editor_start", Tab.EDITOR, doneImages)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_11_editor_start() = shot("land_11_editor_start", Tab.EDITOR, doneImages)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_14_editor_overview() = shot("tablet_14_editor_overview", Tab.EDITOR, setup = { openEditor(it, null) })

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_58_editor_save_as() =
        shot("phone_58_editor_save_as", Tab.EDITOR, setup = { openEditor(it, null) }) {
            openMenu()
            rule.onNodeWithText("حفظ باسم").performClick()
            rule.mainClock.advanceTimeBy(1_000)
        }


    // ------------------------------------------------------------------ 3.0.28: Subtitle Edit's tools

    private val replaceEntries = listOf(
        SubEntry(361000, 363000, "اتساءل .. اذا كانت رون تشان ستسعد ."),
        SubEntry(363500, 365000, "هل أنت بخير ؟"),
        SubEntry(365400, 367000, "- نعم ، أنا بخير\n- حقًا ؟"),
        SubEntry(367500, 368600, "رون تشان !"),
        SubEntry(369000, 371000, "لا شيء هنا يحتاج تعديلًا")
    )

    private fun openReplaceSample(vm: MainViewModel) {
        // the activity's own files (the view model's application can be an earlier test's)
        ReplaceRules.save(
            rule.activity,
            listOf(
                MultiReplace.Category("ترقيم عربي", true, listOf(
                    MultiReplace.Rule(" +([.؟!،])", "$1", "المسافة قبل علامة الترقيم", true, MultiReplace.Type.RegularExpression),
                    MultiReplace.Rule("..", "…", "نقطتان", true, MultiReplace.Type.CaseSensitive)
                )),
                MultiReplace.Category("أسماء", false, listOf(MultiReplace.Rule("رون تشان", "رون-تشان", "", true, MultiReplace.Type.CaseInsensitive, wholeWord = true)))
            )
        )
        vm.editor.previewForTest("الحلقة 3", replaceEntries, emptyList(), null)
    }

    /** Lines picked by a long press (Subtitle Edit's selection), the bar of their tools. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_36_editor_marks() =
        shot("phone_36_editor_marks", Tab.EDITOR, setup = { openEditor(it, null); it.editor.startMarking(1); it.editor.toggleMark(3) })

    /** «Reverse RTL start/end (selected lines)» on two picked lines; the others as they were. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_37_marks_reversed() =
        shot("phone_37_marks_reversed", Tab.EDITOR, setup = {
            openReplaceSample(it); it.editor.startMarking(0); it.editor.toggleMark(3); it.editor.rtlToolMarked(RtlTool.REVERSE)
        })

    /** Find and replace: «؟» found, lit in its line. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_38_find_replace() =
        shot("phone_38_find_replace", Tab.EDITOR, setup = { openReplaceSample(it) }) {
            rule.onNode(androidx.compose.ui.test.hasContentDescription("بحث واستبدال")).performClick()
            rule.mainClock.advanceTimeBy(800)
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput(" ؟")
            rule.onNodeWithContentDescription("التالي").performClick()
            rule.mainClock.advanceTimeBy(1_000)
        }

    /** Multiple replace: the rules. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_39_multiple_replace_rules() =
        shot("phone_39_multiple_replace_rules", Tab.EDITOR, setup = { openReplaceSample(it) }) {
            rule.onNodeWithContentDescription("الأدوات").performClick()
            rule.mainClock.advanceTimeBy(500)
            rule.onNodeWithText("استبدال متعدد").performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }

    /** Multiple replace: what the rules do, line by line. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_40_multiple_replace_preview() =
        shot("phone_40_multiple_replace_preview", Tab.EDITOR, setup = { openReplaceSample(it) }) {
            rule.onNodeWithContentDescription("الأدوات").performClick()
            rule.mainClock.advanceTimeBy(500)
            rule.onNodeWithText("استبدال متعدد").performClick()
            rule.mainClock.advanceTimeBy(1_500)
            rule.onNodeWithText("المعاينة", substring = true).performClick()
            rule.mainClock.advanceTimeBy(1_000)
        }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_12_multiple_replace() =
        shot("tablet_12_multiple_replace", Tab.EDITOR, setup = { openReplaceSample(it) }) {
            rule.onNodeWithContentDescription("الأدوات").performClick()
            rule.mainClock.advanceTimeBy(500)
            rule.onAllNodesWithText("استبدال متعدد").onFirst().performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_7_editor() = shot("land_7_editor", Tab.EDITOR, setup = { openEditor(it, 3) })
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_7_editor() = shot("tablet_7_editor", Tab.EDITOR, setup = { openEditor(it, 1) })
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_8_upright_editor() = shot("tablet_8_upright_editor", Tab.EDITOR, setup = { openEditor(it, 0) })

    /** 3.0.29: the night's true black (OLED), on the extraction tab and on the appearance page. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_41_night() =
        shot("phone_41_night", Tab.EXTRACT, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE, black = true)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_42_night_appearance() =
        shot("phone_42_night_appearance", Tab.SETTINGS, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE, black = true) {
            rule.onNodeWithText("المظهر").performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }
    /** 3.0.36: a narrow phone (or a large display size), «شفق» chosen: the five orbs fit, every ring round. */
    @Test @Config(qualifiers = "w340dp-h740dp-port-night-xxhdpi") fun phone_60_narrow_appearance_dusk() =
        shot("phone_60_narrow_appearance_dusk", Tab.SETTINGS, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK to com.abdulrahman.hardsubocr.ui.theme.Design.DUSK) {
            rule.onNodeWithText("المظهر").performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }
    /**
     * 3.0.36: an old Arabic subtitle (Windows-1256, written here from lines of this test) opened in the
     * editor: Subtitle Edit's encoding found, saved as UTF-8; then its «manually chosen encoding» list
     * and the preview of the file in it.
     */
    private val oldArabic: ByteArray
        get() = buildString {
            listOf("مرحبًا، هذا ملف ترجمة قديم.", "هل تقرأ الحروف صحيحة الآن؟", "- نعم.\r\n- إذن لنحفظه بترميز UTF-8.").forEachIndexed { i, t ->
                append("${i + 1}\r\n00:00:0${i * 2},000 --> 00:00:0${i * 2 + 1},500\r\n$t\r\n\r\n")
            }
        }.toByteArray(charset("windows-1256"))

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_61_editor_encoding() =
        shot("phone_61_editor_encoding", Tab.EDITOR, setup = {
            val ed = it.editor
            ed.openBytesForTest("ترجمة قديمة.srt", oldArabic)
            org.junit.Assert.assertEquals(1256, ed.readEnc?.codePage)
            org.junit.Assert.assertEquals(if (it.s.bom) com.abdulrahman.hardsubocr.core.TextEnc.Utf8WithBom else com.abdulrahman.hardsubocr.core.TextEnc.Utf8WithoutBom, ed.saveEnc)
            org.junit.Assert.assertEquals("هل تقرأ الحروف صحيحة الآن؟", ed.cues[1].e.text)
        }) {
            openMenu()
            rule.onNodeWithText("الترميز").performClick()
            rule.mainClock.advanceTimeBy(1_200)
        }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_62_editor_encoding_manual() =
        shot("phone_62_editor_encoding_manual", Tab.EDITOR, setup = { it.editor.openBytesForTest("ترجمة قديمة.srt", oldArabic) }) {
            openMenu()
            tool("الترميز")
            tool("إعادة فتح الملف بترميز آخر")
            rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("إعادة فتح الملف بهذا الترميز"))
            rule.mainClock.advanceTimeBy(800)
        }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_43_graphite_light() =
        shot("phone_43_graphite_light", Tab.EXTRACT, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_23_appearance() = shot("phone_23_appearance", Tab.SETTINGS) {
        rule.onNodeWithText("المظهر").performClick()
        rule.mainClock.advanceTimeBy(1_500)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_24_appearance_sand_light() =
        shot("phone_24_appearance_sand_light", Tab.SETTINGS, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT to com.abdulrahman.hardsubocr.ui.theme.Design.SAND) {
            rule.onNodeWithText("المظهر").performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_25_sapphire() =
        shot("phone_25_sapphire", Tab.EXTRACT, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK to com.abdulrahman.hardsubocr.ui.theme.Design.SAPPHIRE)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_26_dusk_light() =
        shot("phone_26_dusk_light", Tab.EXTRACT, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT to com.abdulrahman.hardsubocr.ui.theme.Design.DUSK)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_27_sand_dark_on_light_phone() =
        shot("phone_27_sand_dark_on_light_phone", Tab.PROCESS, done, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK to com.abdulrahman.hardsubocr.ui.theme.Design.SAND)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_9_dusk_editor() =
        shot("tablet_9_dusk_editor", Tab.EDITOR, setup = { openEditor(it, 1) }, look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK to com.abdulrahman.hardsubocr.ui.theme.Design.DUSK)

    /** 3.0.36: Settings → ملف الترجمة: the file's settings; the right-to-left tools are the editor's, by hand. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_28_subtitle_file() = shot("phone_28_subtitle_file", Tab.SETTINGS) {
        rule.onNodeWithText("ملف الترجمة").performClick()
        rule.mainClock.advanceTimeBy(1_500)
    }

    /** The deck on the extraction tab: the engine card opened by its own header. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_29_deck_engine() = shot("phone_29_deck_engine", Tab.EXTRACT) {
        rule.onNodeWithText("محرك القراءة").performClick()
        rule.mainClock.advanceTimeBy(1_500)
    }

    /** 3.0.52: what the engines are given to read of a subtitle: its letters, or the picture as it is. */
    private fun readingShot(name: String, engine: com.abdulrahman.hardsubocr.core.EngineKind, setup: (MainViewModel) -> Unit = {}) =
        shot(name, Tab.EXTRACT, setup = { vm -> vm.chooseEngine(engine); setup(vm) }) {
            if (rule.onAllNodesWithText("معالجة الصورة").fetchSemanticsNodes().isEmpty()) {
                rule.onNodeWithText("محرك القراءة").performClick()
                rule.mainClock.advanceTimeBy(1_500)
            }
            rule.onNodeWithText("الصورة الأصلية").performScrollTo()
            rule.mainClock.advanceTimeBy(800)
            // ...and what it says of the choice, clear of the bar
            rule.onRoot().performTouchInput { swipe(Offset(centerX, centerY + 260f), Offset(centerX, centerY - 420f), 600) }
            rule.mainClock.advanceTimeBy(1_500)
        }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_29d_gemini_reading() =
        readingShot("phone_29d_gemini_reading", com.abdulrahman.hardsubocr.core.EngineKind.GEMINI)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_29b_lens_reading() =
        readingShot("phone_29b_lens_reading", com.abdulrahman.hardsubocr.core.EngineKind.LENS)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_29c_vision_reading_light() {
        var model: MainViewModel? = null
        readingShot("phone_29c_vision_reading_light", com.abdulrahman.hardsubocr.core.EngineKind.VISION) { vm ->
            model = vm
            vm.setKey(com.abdulrahman.hardsubocr.core.EngineKind.VISION, "AIza-test-only"); vm.saveKeys()
        }
        model?.let { it.setKey(com.abdulrahman.hardsubocr.core.EngineKind.VISION, ""); it.saveKeys() }
    }

    // ------------------------------------------------------------------ 3.0.61: a picture nothing was read in keeps its time, with a dash

    private fun unreadShot(name: String, engine: com.abdulrahman.hardsubocr.core.EngineKind, on: Boolean, light: Boolean = false) {
        var model: MainViewModel? = null
        shot(name, Tab.EXTRACT, look = (if (light) com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT else com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK) to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE,
            setup = { vm -> model = vm; vm.chooseEngine(engine); if (engine == com.abdulrahman.hardsubocr.core.EngineKind.VISION) { vm.setKey(engine, "AIza-test-only"); vm.saveKeys() }; vm.chooseMarkUnread(false) }) {
            if (rule.onAllNodesWithText("معالجة الصورة").fetchSemanticsNodes().isEmpty()) { rule.onNodeWithText("محرك القراءة").performClick(); rule.mainClock.advanceTimeBy(1_500) }
            rule.onNodeWithText("إبقاء السطر غير المقروء").performScrollTo(); rule.mainClock.advanceTimeBy(800)
            if (on) { rule.onNodeWithText("إبقاء السطر غير المقروء").performClick(); rule.mainClock.advanceTimeBy(1_200); org.junit.Assert.assertTrue(model!!.markUnread) }
            // ...and what it says of itself, clear of the bar
            rule.onRoot().performTouchInput { swipe(Offset(width * 0.3f, height * 0.6f), Offset(width * 0.3f, height * 0.36f), 600) }
            rule.mainClock.advanceTimeBy(1_500)
        }
        model?.let { it.chooseMarkUnread(false); if (engine == com.abdulrahman.hardsubocr.core.EngineKind.VISION) { it.setKey(engine, ""); it.saveKeys() } }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_29e_lens_unread() = unreadShot("phone_29e_lens_unread", com.abdulrahman.hardsubocr.core.EngineKind.LENS, on = true)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_29f_vision_unread_light() = unreadShot("phone_29f_vision_unread_light", com.abdulrahman.hardsubocr.core.EngineKind.VISION, on = false, light = true)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_29e_lens_unread() = unreadShot("land_29e_lens_unread", com.abdulrahman.hardsubocr.core.EngineKind.LENS, on = true)

    /** The result says how many there are, and keeps their pictures. */
    private val doneUnread = JobState.Done(
        outputs = listOf(doneImages.outputs[0].copy(unread = 3)), stopped = false, elapsedSec = 412.0, summary = "اكتمل الاستخراج: 612 ترجمة"
    )
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_3e_done_unread() = shot("phone_3e_done_unread", Tab.PROCESS, doneUnread)

    /** In the editor they are among the lines to go over, each with its picture beside it: a line said, one of the top, a text of the picture. */
    private fun openUnread(vm: MainViewModel, select: Int?) {
        val said = listOf("هوليا هي آخر همي الآن", "أريد أمي", "بخير بخير أجل أنا بخير", "أبي", "هوليا. استيقظي")
        val lines = said.mapIndexed { k, t -> SubEntry(724_310L + 3_000 * k, 726_120L + 3_000 * k, when (k) { 1 -> "-"; 2 -> "{\\an8}-"; 4 -> "{\\an5}-"; else -> t }) }
        val pics = lines.mapIndexed { k, e -> val uri = Uri.parse("content://sample/unread/$k"); PictureLoader.fixed[uri] = stripOf(listOf(said[k]), k * 9).asImageBitmap(); EditorPic(e.startMs, e.endMs, uri, com.abdulrahman.hardsubocr.core.Timestamps.vsfName(e.startMs, e.endMs)) }
        vm.editor.previewForTest("الحلقة 12", lines, pics, select)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_22b_editor_unread() = shot("phone_22b_editor_unread", Tab.EDITOR, setup = { openUnread(it, null) }) {
        rule.onNodeWithText("للمراجعة 3").performClick(); rule.mainClock.advanceTimeBy(1_000)
    }

    // ------------------------------------------------------------------ 3.0.30: the key step, the key dialog, Thmanyah everywhere

    private val visionNoKey: (MainViewModel) -> Unit = { vm -> vm.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.VISION) }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_44_vision_key_step() =
        shot("phone_44_vision_key_step", Tab.EXTRACT, setup = visionNoKey)

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_45_key_entry() =
        shot("phone_45_key_entry", Tab.EXTRACT, setup = visionNoKey) {
            rule.onNodeWithText("إدخال المفتاح").performClick()
            rule.mainClock.advanceTimeBy(1_000)
            // 3.0.29's button opened the engine card, open already: nothing seemed to happen
            rule.onNodeWithText("مفتاح Google Vision").assertExists()
        }

    /** A key typed and saved in the card: the card moves on to the source by itself. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_47_key_saved_moves_on() {
        var model: MainViewModel? = null
        shot("phone_47_key_saved_moves_on", Tab.EXTRACT, setup = { vm ->
            model = vm
            vm.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.GEMINI)
            vm.setKey(com.abdulrahman.hardsubocr.core.EngineKind.GEMINI, ""); vm.saveKeys()
        }) {
            rule.onNodeWithText("أدخل مفتاح Gemini").assertExists()
            rule.onNodeWithText("إدخال المفتاح").performClick()
            rule.mainClock.advanceTimeBy(1_000)
            rule.onNodeWithText("مفتاح Gemini").performTextInput("AIza-test-only")
            rule.onNodeWithText("مفتاح Gemini").performImeAction()
            rule.mainClock.advanceTimeBy(1_500)
            rule.onNodeWithText("اختر فيديو").assertExists()
        }
        model?.let { it.setKey(com.abdulrahman.hardsubocr.core.EngineKind.GEMINI, ""); it.saveKeys() }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_46_engine_tiles() =
        shot("phone_46_engine_tiles", Tab.EXTRACT, setup = visionNoKey) {
            rule.onNodeWithText("محرك القراءة").performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }

    // ------------------------------------------------------------------ 3.0.31: the bar folded, a page sliding in, the new card and mark

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_48_bar_folded() =
        shot("phone_48_bar_folded", Tab.EXTRACT) {
            rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.75f, endY = bottom * 0.35f, durationMillis = 400) }
            rule.mainClock.advanceTimeBy(1_200)
        }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_49_settings_sliding_in() =
        shot("phone_49_settings_sliding_in", Tab.SETTINGS) {
            rule.mainClock.autoAdvance = false
            rule.onNodeWithText("المظهر").performClick()
            rule.mainClock.advanceTimeBy(120)
        }

    /** A page pulled back by a finger still on it: it follows the finger, the list under it shows. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_51_page_pulled_back() =
        shot("phone_51_page_pulled_back", Tab.SETTINGS) {
            rule.onNodeWithText("المظهر").performClick()
            rule.mainClock.advanceTimeBy(1_000)
            rule.onRoot().performTouchInput {
                down(androidx.compose.ui.geometry.Offset(width * 0.8f, height * 0.55f))
                repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.035f, 0f)) }
            }
            rule.mainClock.advanceTimeBy(100)
        }

    /** Let go past a third of the way: the page goes, the list is back as it was. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_52_page_swiped_away() =
        shot("phone_52_page_swiped_away", Tab.SETTINGS) {
            rule.onNodeWithText("المظهر").performClick()
            rule.mainClock.advanceTimeBy(1_000)
            org.junit.Assert.assertTrue("the page is open", rule.onAllNodesWithText("الوضع").fetchSemanticsNodes().isNotEmpty())
            rule.onRoot().performTouchInput {
                down(androidx.compose.ui.geometry.Offset(width * 0.8f, height * 0.55f))
                repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.04f, 0f)) }
                up()
            }
            rule.mainClock.advanceTimeBy(1_500)
            org.junit.Assert.assertTrue("the page is gone", rule.onAllNodesWithText("الوضع").fetchSemanticsNodes().isEmpty())
            rule.onNodeWithText("المظهر").assertExists()
        }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_50_step_source() =
        shot("phone_50_step_source", Tab.EXTRACT)

    // ------------------------------------------------------------------ 3.0.27: home, motion, the glow, the glass

    /** 3.0.60: a film chosen that lines were taken from before, as they would be now: the ready card offers them. */
    private val filmBefore: (MainViewModel) -> Unit = { vm ->
        val out = com.abdulrahman.hardsubocr.data.FolderRef(Uri.parse("content://sample/tree"), "doc:out", "ترجمات المسلسل")
        vm.setFilmForTest(
            PickedFile(Uri.parse("content://sample/film.mkv"), "Shura no Toki EP 10.mkv"),
            com.abdulrahman.hardsubocr.video.VideoInfo(1_470_000_000L, 1920, 1080, 0, 23.976f, "video/avc"), out,
            MainViewModel.Before("Shura no Toki EP 10 (2)", com.abdulrahman.hardsubocr.core.Extraction(
                "Shura no Toki EP 10.mkv", "Shura no Toki EP 10", "", "Shura no Toki EP 10", out.serialize(), null, 298, 3, listOf("Google Lens"), 0L))
        )
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_200_film_before() = shot("phone_200_film_before", Tab.EXTRACT, setup = filmBefore)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_201_film_before_light() = shot("phone_201_film_before_light", Tab.EXTRACT, look = graphiteLight, setup = filmBefore) { push(420) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_70_film_before() = shot("land_70_film_before", Tab.EXTRACT, setup = filmBefore)

    /** A folder of pictures chosen: the next-step card says all is set. */
    private val folderChosen: (MainViewModel) -> Unit = { vm ->
        vm.setFolderForTest(com.abdulrahman.hardsubocr.data.FolderRef(Uri.parse("content://sample/tree"), "doc:eps", "الحلقة 12_RGBImages"), 612)
    }

    /**
     * Frames of a motion: [act] at time 0, then a picture every [stepMs] ms, side by side at a third of
     * their size, in build/shots/[name].png.
     */
    private fun filmstrip(name: String, frames: Int, stepMs: Long, act: () -> Unit) {
        val view = rule.activity.window.decorView
        rule.mainClock.autoAdvance = false
        val pics = ArrayList<Bitmap>()
        try {
            act()
            for (k in 0 until frames) {
                if (k > 0) rule.mainClock.advanceTimeBy(stepMs) else rule.mainClock.advanceTimeByFrame()
                // the clock stays where it is; what the main thread still has to do is done (the renderer's buffer)
                rule.waitForIdle()
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                // with the clock held the GPU renderer gives no frame here: the frames are drawn in software
                // (the bar's glass is then a plain tint; the cards, their sizes and gaps are drawn as they are)
                val full = runCatching { hardwareShot(view) }.getOrElse {
                    Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b -> view.draw(android.graphics.Canvas(b)) }
                }
                pics += Bitmap.createScaledBitmap(full, full.width / 3, full.height / 3, true)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        val w = pics.sumOf { it.width } + (pics.size - 1) * 6
        val out = Bitmap.createBitmap(w, pics[0].height + 40, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(android.graphics.Color.WHITE)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; color = android.graphics.Color.BLACK }
        var x = 0f
        pics.forEachIndexed { k, b ->
            c.drawBitmap(b, x, 40f, null)
            c.drawText(if (k == 0) "0 ms" else "${k * stepMs} ms", x + 8f, 30f, p)
            x += b.width + 6
        }
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_31_ready() = shot("phone_31_ready", Tab.EXTRACT, setup = folderChosen)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_31b_ready_light() =
        shot("phone_31b_ready_light", Tab.EXTRACT, setup = folderChosen)

    /** The source card open and the tab scrolled: its content passes under the glass bar. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_32_bar_over_content() = shot("phone_32_bar_over_content", Tab.EXTRACT) {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 700f) }
        rule.mainClock.advanceTimeBy(1_000)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_32b_bar_over_content_light() = shot("phone_32b_bar_over_content_light", Tab.EXTRACT) {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 700f) }
        rule.mainClock.advanceTimeBy(1_000)
    }

    /** A card of the deck opening (the engine card, while the source card closes), frame by frame. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_33_deck_motion_open() = shot("phone_33_deck_motion_open", Tab.EXTRACT) {
        filmstrip("phone_33_strip_open", 9, 50) { rule.onNodeWithText("محرك القراءة").performSemanticsAction(SemanticsActions.OnClick) }
        rule.mainClock.advanceTimeBy(1_000)
    }

    /** The open card closing by its header, frame by frame. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_34_deck_motion_close() = shot("phone_34_deck_motion_close", Tab.EXTRACT) {
        filmstrip("phone_34_strip_close", 9, 50) { rule.onNodeWithText("المصدر").performSemanticsAction(SemanticsActions.OnClick) }
        rule.mainClock.advanceTimeBy(1_000)
    }

    // ------------------------------------------------------------------ 3.0.56: the editor's player

    /** A long subtitle over a film of 42 minutes, the film at 12:35, a line every two or three seconds. */
    private val filmLines: List<com.abdulrahman.hardsubocr.core.SubEntry> by lazy {
        val said = listOf("لم أنظر إلى أحد غيرك قط", "أعرف ذلك", "كنا نظن أن الشتاء لن ينتهي\nلكن الربيع جاء في موعده", "هل رأيت إلى أين ذهب؟", "سأعود قبل أن تغيب الشمس", "شكرًا لك… لن أنسى هذا أبدًا", "انتبه! الحافة قريبة جدًّا")
        List(940) { k -> val at = 1_200L + k * 2_620L + (k % 3) * 210L; com.abdulrahman.hardsubocr.core.SubEntry(at, at + 1_250 + (k % 4) * 260, said[k % said.size]) }
    }

    private fun filmShot(
        name: String, select: Int? = null, full: Boolean = false, look: Pair<com.abdulrahman.hardsubocr.ui.theme.ThemeMode, com.abdulrahman.hardsubocr.ui.theme.Design>? = null,
        plays: Boolean = false, told: Int = 99, act: (TimeHand) -> Unit = {}
    ) {
        lateinit var vm: MainViewModel
        MpvPlayer.pretended = { it.pretend(length = 2_532.0, shape = 16f / 9f, at = 755.34, plays = plays) }
        try {
            shot(name, Tab.EDITOR, look = look, setup = { v ->
                vm = v
                v.framesForTest = SceneFrames()
                v.s.heldFilmTold = told
                v.editor.previewForTest("الحلقة 12", filmLines, emptyList(), null)
                v.editor.linkVideo(android.net.Uri.parse("content://sample/film.mp4"), "الحلقة 12.mp4")
            }) {
                rule.mainClock.autoAdvance = false
                rule.runOnUiThread { vm.editorHandForTest!!.let { h -> h.frames!!.want(755_340_000, 753_000_000, 757_500_000); h.goTo(755_340_000) } }
                rule.mainClock.advanceTimeBy(600)
                if (select != null) { rule.runOnUiThread { vm.editorHandForTest!!.frames!!.want(742_900_000, 741_500_000, 745_000_000); vm.editor.selected = select }; rule.mainClock.advanceTimeBy(900) }
                if (full) { rule.runOnUiThread { vm.editor.fullscreen = true }; rule.mainClock.advanceTimeBy(900) }
                act(vm.editorHandForTest!!)
            }
        } finally { MpvPlayer.pretended = null }
    }

    private val timeBar get() = rule.onNode(androidx.compose.ui.test.hasContentDescription("الوقت في الفيديو"))
    /** A finger where the bar lies in its place, [at] of its width. */
    private fun fingerOnBar(at: Float) = timeBar.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * at, height - 11.dp.toPx())) }
    private fun fingerBy(dp: Float, times: Int) = repeat(times) { timeBar.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(dp.dp.toPx(), 0f)) }; rule.mainClock.advanceTimeByFrame() }

    /** Held where the playhead is until the strip opens, then on by some frames. */
    private fun heldOpen(@Suppress("UNUSED_PARAMETER") h: TimeHand) { fingerOnBar(0.31f); repeat(60) { rule.mainClock.advanceTimeByFrame() }; fingerBy(5f, 9); repeat(30) { rule.mainClock.advanceTimeByFrame() } }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_120_film() = filmShot("phone_120_film")
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_120b_film_told() = filmShot("phone_120b_film_told", told = 0) { rule.mainClock.advanceTimeBy(900) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_121_film_line_open() = filmShot("phone_121_film_line_open", select = 283)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_122_film_time_open() = filmShot("phone_122_film_time_open") { heldOpen(it) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_123_film_time_open_light() = filmShot("phone_123_film_time_open_light", select = 283) { heldOpen(it) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_124_film_on_its_way() = filmShot("phone_124_film_on_its_way") { fingerOnBar(0.31f); rule.mainClock.advanceTimeByFrame(); fingerBy(14f, 9); repeat(12) { rule.mainClock.advanceTimeByFrame() } }
    @Test @Config(qualifiers = "w360dp-h640dp-port-night-xhdpi") fun phone_125_film_small() = filmShot("phone_125_film_small", select = 283)
    // 3.0.57: the speeds, out of their button
    private fun speeds() { rule.onNode(androidx.compose.ui.test.hasContentDescription("سرعة التشغيل", substring = true)).performClick(); rule.mainClock.advanceTimeBy(900) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_128_film_speeds() = filmShot("phone_128_film_speeds", select = 283) { speeds() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_25_film_speeds() = filmShot("land_25_film_speeds", full = true) { speeds() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_129_speeds_opening() = filmShot("phone_129_speeds_opening") {
        filmstrip("phone_129_strip_open", 12, 32) { rule.onNode(androidx.compose.ui.test.hasContentDescription("سرعة التشغيل", substring = true)).performTouchInput { down(center); advanceEventTime(60); up() } }
        rule.mainClock.autoAdvance = false
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_20_film() = filmShot("land_20_film", select = 283)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_21_film_time_open() = filmShot("land_21_film_time_open") { heldOpen(it) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_22_film_whole_screen() = filmShot("land_22_film_whole_screen", full = true)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_23_film_whole_screen_open() = filmShot("land_23_film_whole_screen_open", full = true) { heldOpen(it) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_50_film() = filmShot("tablet_50_film", select = 283)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_51_film_time_open() = filmShot("tablet_51_film_time_open", select = 283) { heldOpen(it) }
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_52_film_upright() = filmShot("tablet_52_film_upright", select = 283) { heldOpen(it) }

    // ------------------------------------------------------------------ 3.0.59: deeper than the frames

    /** A finger stays on the film ([x], [y] of the screen), rises by [up] dp and goes over it by [by] dp. */
    private fun heldOnFilm(x: Float, y: Float, up: Float, by: Float) {
        rule.mainClock.autoAdvance = false
        fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame() }
        // (where the strip lies is known once it has been drawn)
        rule.activity.window.decorView.let { v -> v.draw(android.graphics.Canvas(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888))) }
        rule.onRoot().performTouchInput { down(Offset(width * x, height * y)) }
        frames(50)
        repeat(10) { rule.onRoot().performTouchInput { moveBy(Offset(0f, -(up / 10).dp.toPx())) }; frames(1) }
        frames(40)
        repeat(20) { rule.onRoot().performTouchInput { moveBy(Offset((by / 20).dp.toPx(), 0f)) }; frames(1) }
        frames(40)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_191_held_frames() = filmShot("phone_191_held_frames", select = 283) { heldOnFilm(0.6f, 0.3f, 0f, 30f) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_192_held_hundredths() = filmShot("phone_192_held_hundredths", select = 283) { heldOnFilm(0.6f, 0.3f, 40f, 30f) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_193_held_thousandths() = filmShot("phone_193_held_thousandths", select = 283) { heldOnFilm(0.6f, 0.3f, 90f, 25f) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_67_held_thousandths() = filmShot("land_67_held_thousandths", select = 283, full = true) { heldOnFilm(0.3f, 0.42f, 90f, 25f) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_74_held_hundredths() = filmShot("tablet_74_held_hundredths", select = 283) { heldOnFilm(0.2f, 0.25f, 40f, 30f) }

    // ------------------------------------------------------------------ 3.0.59: the styles and the tags of a script

    /** The same subtitle as a script, in styles of its own, over the film; [text]: of the open line. */
    private fun assShot(
        name: String, select: Int? = 283, text: String? = null, film: Boolean = true, look: Pair<com.abdulrahman.hardsubocr.ui.theme.ThemeMode, com.abdulrahman.hardsubocr.ui.theme.Design>? = null,
        first: (MainViewModel) -> Unit = {}, set: (SubtitleEditor) -> Unit = {}, plays: (MpvPlayer) -> Unit = {}, act: (MainViewModel) -> Unit = {}
    ) {
        lateinit var vm: MainViewModel
        AssScreen.atOnce = true
        com.abdulrahman.hardsubocr.data.FontShelf.phones = File(System.getenv("HSOCR_PHONE_FONTS") ?: "/usr/share/fonts").walkTopDown().filter { it.isDirectory }.map { it.path }.toList()
        MpvPlayer.pretended = { it.pretend(length = 2_532.0, shape = 16f / 9f, at = 743.2, plays = false).also(plays) }
        if (film) EditorPlayerUi.stillForTest = sceneAt(743_200_000)
        try {
            shot(name, Tab.EDITOR, look = look, setup = { v ->
                vm = v
                first(v)
                v.framesForTest = SceneFrames()
                v.s.heldFilmTold = 99
                v.editor.previewForTest("الحلقة 12", filmLines, emptyList(), null)
                v.editor.filmIs(1920 to 1080)
                v.editor.convertTo(com.abdulrahman.hardsubocr.core.SubFormat.ASSA)
                asScript(v.editor)
                if (select != null && text != null) v.editor.setText(select, text)
                set(v.editor)
                if (film) v.editor.linkVideo(android.net.Uri.parse("content://sample/film.mp4"), "الحلقة 12.mp4")
            }) {
                rule.mainClock.autoAdvance = false
                if (film) rule.runOnUiThread { vm.editorHandForTest!!.let { h -> h.frames!!.want(743_200_000, 741_500_000, 746_000_000); h.goTo(743_200_000) } }
                rule.mainClock.advanceTimeBy(600)
                if (select != null) { rule.runOnUiThread { vm.editor.selected = select }; rule.mainClock.advanceTimeBy(1_200) }
                act(vm)
                rule.mainClock.advanceTimeBy(300)
            }
        } finally { MpvPlayer.pretended = null; AssScreen.atOnce = false; EditorPlayerUi.stillForTest = null }
    }

    private fun asScript(ed: SubtitleEditor) {
        val own = ed.styles.first()
        val c = com.abdulrahman.hardsubocr.core.AssColor
        ed.restyle(listOf(
            own,
            own.copy(name = "أعلى الشاشة", alignment = 8, primary = c.of(0xFF, 0xE0, 0x8A)),
            own.copy(name = "لافتة", size = 64.0, primary = c.of(0x23, 0x2A, 0x33), outline = c.of(0xF4, 0xF1, 0xE6), outlineWidth = 5.0, shadowDepth = 0.0),
            own.copy(name = "أغنية", italic = true, primary = c.of(0xC9, 0xF0, 0xFF), outline = c.of(0x16, 0x4A, 0x7A), outlineWidth = 4.0, shadowDepth = 0.0),
            own.copy(name = "ملاحظة المترجم", size = 44.0, alignment = 8, border = com.abdulrahman.hardsubocr.core.AssStyle.BOX, outline = c.of(0, 0, 0, 0x60))
        ))
        ed.assign(ed.cues.indices.filter { it % 9 == 4 }, "أغنية"); ed.assign(ed.cues.indices.filter { it % 17 == 11 }, "لافتة"); ed.assign(ed.cues.indices.filter { it % 23 == 5 }, "أعلى الشاشة")
    }
    private val tagged = "{\\fad(200,300)\\fe-1}هل رأيت {\\i1\\c&H4DC9FF&}إلى أين{\\i0\\c} ذهب؟"
    private fun waits(ms: Long = 900) = rule.mainClock.advanceTimeBy(ms)
    private fun tagsOpen(page: TagPage? = null) { rule.onNodeWithContentDescription("الوسوم").performClick(); waits(); if (page != null) { rule.onAllNodesWithText(page.title).onLast().performClick(); waits(1_200) } }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_150_ass_line() = assShot("phone_150_ass_line", text = tagged) { vm -> rule.runOnUiThread { vm.editorHandForTest!!.goTo(743_700_000) }; rule.mainClock.advanceTimeBy(900) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_151_tags() = assShot("phone_151_tags", text = tagged) { tagsOpen() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_152_tags_place() = assShot("phone_152_tags_place", text = "{\\pos(960,300)}" + tagged) { tagsOpen(TagPage.PLACE) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_153_tags_font() = assShot("phone_153_tags_font", text = "{\\fs96}" + tagged) { tagsOpen(TagPage.FONT) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_154_tags_colors() = assShot("phone_154_tags_colors", text = tagged) { tagsOpen(TagPage.COLORS) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_155_tags_edges() = assShot("phone_155_tags_edges", text = "{\\bord8\\blur3}" + tagged) { tagsOpen(TagPage.EDGES) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_156_tags_turn() = assShot("phone_156_tags_turn", text = "{\\pos(960,540)\\frz-18\\fs90}" + tagged) { tagsOpen(TagPage.TURN) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_157_tags_fade() = assShot("phone_157_tags_fade", text = tagged) { tagsOpen(TagPage.FADE) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_158_tags_clip() = assShot("phone_158_tags_clip", text = "{\\clip(700,900,1300,1080)}" + tagged) { tagsOpen(TagPage.CLIP) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_159_tags_line() = assShot("phone_159_tags_line", text = tagged) { tagsOpen(TagPage.LINE) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_160_tags_raw() = assShot("phone_160_tags_raw", text = "{\\pos(960,300)}" + tagged) { tagsOpen(TagPage.RAW) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_161_fonts() = assShot("phone_161_fonts", text = tagged) { tagsOpen(TagPage.FONT); rule.onNodeWithContentDescription("الخط: Arial").performClick(); waits(1_500) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_162_line_styles() = assShot("phone_162_line_styles", text = tagged) { rule.onNodeWithContentDescription("النمط:", substring = true).performClick(); waits(1_200) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_163_tags_move() = assShot("phone_163_tags_move", text = "{\\move(500,500,1400,300)}" + tagged) { tagsOpen(TagPage.PLACE) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_164_tags_depth() = assShot("phone_164_tags_depth", text = "{\\pos(960,540)\\frx35\\fry-40\\fs110}" + tagged) { tagsOpen(TagPage.TURN); rule.onNodeWithText("في العمق").performClick(); waits() }
    private val sung = "{\\fe-1\\k60}هل {\\k90}رأيت {\\k40}إلى {\\k60}أين {\\k100}ذهب؟"
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_165_tags_change() = assShot("phone_165_tags_change", text = "{\\t(300,1500,1.6,\\fs110\\c&H4DC9FF&)}" + tagged) { tagsOpen(TagPage.CHANGE) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_166_change_colors() = assShot("phone_166_change_colors", text = "{\\t(300,1500,1.6,\\fs110\\c&H4DC9FF&)}" + tagged) { tagsOpen(TagPage.CHANGE); rule.onAllNodesWithText("الألوان").onLast().performClick(); waits(1_500) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_167_karaoke() = assShot("phone_167_karaoke", text = sung) { tagsOpen(TagPage.KARAOKE) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_168_karaoke_word() = assShot("phone_168_karaoke_word", text = sung) { tagsOpen(TagPage.KARAOKE); rule.onNodeWithContentDescription("المقاطع").performTouchInput { val x = width * 0.28f; down(androidx.compose.ui.geometry.Offset(x, height * 0.4f)); up() }; waits() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_169_tags_no_film() = assShot("phone_169_tags_no_film", text = "{\\pos(960,300)}" + tagged, film = false) { tagsOpen(TagPage.PLACE) }
    // several lines picked: their style and their tags
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_183_marked() = assShot("phone_183_marked", select = null, set = { ed -> ed.startMarking(0); ed.toggleMark(1); ed.toggleMark(3) })
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_64_marked_tags() = assShot("land_64_marked_tags", select = null, set = { ed -> ed.startMarking(283); ed.toggleMark(285) }) { tagsOpen(TagPage.EDGES) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_65_karaoke() = assShot("land_65_karaoke", text = sung) { tagsOpen(TagPage.KARAOKE) }
    // the styles' page, over the film's picture
    private fun stylesOpen(edit: String? = null, part: String? = null) {
        openMenu(); rule.onAllNodesWithText("الأنماط").onLast().performClick(); waits(1_500)
        if (edit != null) { rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("\u2068$edit\u2069")); waits(300); rule.onAllNodesWithText("\u2068$edit\u2069").onLast().performClick(); waits(1_500) }
        // (3.0.60: on the bar; the same name heads the part's own card)
        if (part != null) { rule.onAllNodes(androidx.compose.ui.test.hasText(part).and(androidx.compose.ui.test.hasClickAction())).onFirst().performClick(); waits(1_400) }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_170_styles() = assShot("phone_170_styles", select = null) { stylesOpen() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_171_style_font() = assShot("phone_171_style_font", select = null) { stylesOpen("أغنية") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_172_style_colors() = assShot("phone_172_style_colors", select = null) { stylesOpen("أغنية", "الألوان") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_173_style_place() = assShot("phone_173_style_place", select = null) { stylesOpen("أعلى الشاشة", "المحاذاة") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_174_style_edge() = assShot("phone_174_style_edge", select = null) { stylesOpen("ملاحظة المترجم", "الحدود") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_175_style_more() = assShot("phone_175_style_more", select = null) { stylesOpen("لافتة", "متنوع") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_176_style_preview() = assShot("phone_176_style_preview", select = null) { stylesOpen("Default", "المعاينة") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_177_style_menu() = assShot("phone_177_style_menu", select = null) { stylesOpen(); rule.onNodeWithContentDescription("خيارات النمط لافتة").performClick(); waits(1_200) }
    /**
     * 3.0.60: the film is played and stopped on a frame whose lines were drawn ahead of it, and something is done to one of them: it is
     * seen as it is done. (Until 3.0.59 only once the film went on: what was drawn ahead was shown without a look at what came after it.)
     */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xhdpi") fun a_change_is_seen_on_a_film_that_stands() {
        org.junit.Assume.assumeTrue(com.abdulrahman.hardsubocr.core.AssDraw.usable)
        val fonts = com.abdulrahman.hardsubocr.data.FontShelf(rule.activity)
        val time = androidx.compose.runtime.mutableLongStateOf(1_000L); var drawn = 0; var s: AssScreen? = null
        rule.setContent {
            val screen = rememberAssScreen(fonts)
            if (screen != null) { s = screen; androidx.compose.foundation.layout.Box(Modifier.size(320.dp, 180.dp)) { AssLines(screen, Modifier.matchParentSize()) { drawn++; time.longValue } } }
        }
        fun rest() = repeat(24) { Thread.sleep(15); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.waitForIdle() }
        fun script(text: String) = rule.runOnUiThread {
            val head = com.abdulrahman.hardsubocr.core.AssHead.fresh("x", 640, 360, com.abdulrahman.hardsubocr.core.AssStyle(size = 70.0)).toString()
            s!!.script(null) { "$head\nDialogue: 0,0:00:00.00,0:00:05.00,Default,,0,0,0,,$text\n" }
        }
        rest(); val view = rule.activity.window.decorView
        rule.runOnUiThread { s!!.film(640, 360); s!!.goesOn(true, 42) }
        script("سطر من الترجمة"); rest(); hardwareShot(view); rest()
        // as it plays: each frame's lines are there before it is
        for (t in listOf(1_042L, 1_084L, 1_126L)) { rule.runOnUiThread { time.longValue = t }; rule.waitForIdle(); hardwareShot(view); rest() }
        rule.runOnUiThread { s!!.goesOn(false, 42) }
        val stood = hardwareShot(view); rest(); hardwareShot(view); val n = drawn
        hardwareShot(view); org.junit.Assert.assertEquals("nothing is drawn anew by itself", n, drawn)
        script("{\\i1\\b0}سطر من الترجمة"); rest()
        val now = hardwareShot(view)
        org.junit.Assert.assertTrue("drawn anew", drawn > n)
        org.junit.Assert.assertFalse("and other than it stood", stood.sameAs(now))
    }

    // 3.0.60: a line put to the top; the fonts beside the picture they are seen on; the tags over a film with lines marked
    private fun cell(n: Int) = rule.onNodeWithContentDescription(AssWords.ALIGN[n - 1]).performClick()
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_202_style_top() = assShot("phone_202_style_top", select = null) { stylesOpen("أغنية", "المحاذاة"); cell(8); waits(500) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_203_style_corner() = assShot("phone_203_style_corner", select = null) { stylesOpen("أغنية", "المحاذاة"); cell(9); waits(2_400) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_204_style_fonts() = assShot("phone_204_style_fonts", select = null) { stylesOpen("أغنية"); rule.onNodeWithContentDescription("الخط:", substring = true).performClick(); waits(1_500) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_71_style_fonts() = assShot("land_71_style_fonts", select = null) { stylesOpen("أغنية"); rule.onNodeWithContentDescription("الخط:", substring = true).performClick(); waits(1_500) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_77_style_fonts() = assShot("tablet_77_style_fonts", select = null) { stylesOpen("أغنية"); rule.onNodeWithContentDescription("الخط:", substring = true).performClick(); waits(1_500) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_205_marked_tags() = assShot("phone_205_marked_tags", select = null, set = { ed -> ed.startMarking(283); ed.toggleMark(285) }) { tagsOpen() }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_206_marked_tags_font() = assShot("phone_206_marked_tags_font", select = null, set = { ed -> ed.startMarking(283); ed.toggleMark(285) }) { tagsOpen(TagPage.FONT) }
    @Test @Config(qualifiers = "w360dp-h640dp-port-notnight-xhdpi") fun phone_207_marked_tags_small() = assShot("phone_207_marked_tags_small", select = null, set = { ed -> ed.startMarking(283); ed.toggleMark(285) }) { tagsOpen() }
    @Test @Config(qualifiers = "w800dp-h1280dp-port-notnight-xhdpi") fun tablet_78_marked_tags() = assShot("tablet_78_marked_tags", select = null, set = { ed -> ed.startMarking(283); ed.toggleMark(285) }) { tagsOpen() }

    // 3.0.63: HYDRA in the tags' panel
    private val hydraC = com.abdulrahman.hardsubocr.core.AssColor
    private fun laid(vararg t: String) = t.flatMap { com.abdulrahman.hardsubocr.core.AssTag.list(it) }
    /** HYDRA's page with what is chosen on it, and what comes of it on the film; [opens]: what is touched there then. */
    private fun hydra(vm: MainViewModel, way: HydraWay, vararg tags: String, opens: String? = null, shows: TagPage? = null, example: Boolean = false, set: (HydraDesk) -> Unit = {}) {
        rule.runOnUiThread { vm.s.hydraLast = "" }
        openMenu(); rule.onAllNodesWithText(HYDRA).onLast().performScrollTo().performClick(); waits(1_400)
        if (example) { rule.onNodeWithText("مثال").performClick(); waits(600) }
        rule.runOnUiThread { val desk = vm.hydra.desk; desk.way = way; desk.hands.laid = laid(*tags); set(desk) }; waits(700)
        if (opens != null) { rule.onAllNodesWithText(opens).onLast().performScrollTo().performClick(); waits(1_200) }
        if (shows != null) {
            // (out of its row, as a finger opens it: the page taken up until the row is clear of the foot)
            val row = when (shows) { TagPage.HYDRA_ONLY -> "الأسطر المقصودة"; TagPage.HYDRA_LINE -> "الوسوم"; else -> "موضعها في السطر" }
            rule.onRoot().performTouchInput { swipe(Offset(width * 0.5f, height * 0.76f), Offset(width * 0.5f, height * if (shows == TagPage.HYDRA_ONLY) 0.3f else 0.56f), 600) }; waits(900)
            val at = rule.onAllNodesWithText(row).onLast().fetchSemanticsNode().boundsInRoot
            rule.onRoot().performTouchInput { click(if (shows == TagPage.HYDRA_LINE) Offset(width * 0.14f, at.bottom + 60f * density) else Offset(width * 0.6f, at.bottom + 34f * density)) }; waits(1_300)
        }
        rule.runOnUiThread { vm.hydra.desk.makeForTest(vm.fonts) }; waits(500)
    }
    private val asked = "هل رأيت إلى أين ذهب؟"
    private val red = "\\c" + "&H3A5CFF&"; private val blue = "\\c" + "&HFFB347&"
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_230_hydra() = assShot("phone_230_hydra", text = asked) { vm -> hydra(vm, HydraWay.TAGS, "\\blur3\\bord6\\3c&H5A2A10&") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_231_hydra_gradient() = assShot("phone_231_hydra_gradient", text = "{\\fs104}" + asked) { vm -> hydra(vm, HydraWay.GRADIENT, red + "\\bord7") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_232_hydra_change() = assShot("phone_232_hydra_change", text = asked) { vm -> hydra(vm, HydraWay.CHANGE, "\\blur4\\fscx130\\fscy130") { it.ask = it.ask.copy(t1 = 600.0, t2 = 1900.0, accel = 1.6) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_233_hydra_special() = assShot("phone_233_hydra_special", text = "{\\fs104\\shad12\\4c&H7A3A20&}" + asked) { vm -> hydra(vm, HydraWay.SPECIAL) { it.special = com.abdulrahman.hardsubocr.core.Hydra.Special.DEPTH } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_234_hydra_place() = assShot("phone_234_hydra_place", text = asked) { vm -> hydra(vm, HydraWay.TAGS, red, shows = TagPage.HYDRA_PLACE) { it.ask = it.ask.copy(place = com.abdulrahman.hardsubocr.core.Hydra.Place.SECTION, at = "إلى أين") } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_235_hydra_line() = assShot("phone_235_hydra_line", text = asked) { vm -> hydra(vm, HydraWay.TAGS, shows = TagPage.HYDRA_LINE) { it.ask = it.ask.copy(tags = com.abdulrahman.hardsubocr.core.Hydra.Tags(flags = setOf('b'), align = 8, fade = 200.0 to 300.0)) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_236_hydra_only() = assShot("phone_236_hydra_only", select = null, set = { ed -> ed.startMarking(283); for (k in 284..292) ed.toggleMark(k) }) { vm -> hydra(vm, HydraWay.TAGS, "\\blur3", shows = TagPage.HYDRA_ONLY) { it.ask = it.ask.copy(only = com.abdulrahman.hardsubocr.core.Hydra.Only(style = "أغنية")) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_237_hydra_vertical() = assShot("phone_237_hydra_vertical", text = "{\\fs120\\bord0\\shad0}" + asked) { vm -> hydra(vm, HydraWay.GRADIENT, blue) { it.ask = it.ask.copy(gradient = com.abdulrahman.hardsubocr.core.Hydra.Gradient.VERTICAL, stripe = 3.0) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_238_hydra_no_film() = assShot("phone_238_hydra_no_film", text = "{\\fs104}" + asked, film = false) { vm -> hydra(vm, HydraWay.GRADIENT, blue) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_239_hydra_color() = assShot("phone_239_hydra_color", text = asked) { vm -> hydra(vm, HydraWay.GRADIENT, red, opens = "الألوان") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_240_hydra_stroke() = assShot("phone_240_hydra_stroke", text = "{\\fs104\\shad12\\4c&H7A3A20&}" + asked) { vm -> hydra(vm, HydraWay.SPECIAL) {
        it.special = com.abdulrahman.hardsubocr.core.Hydra.Special.SHADOW_FROM_CLIP; it.hands.drawn = listOf(com.abdulrahman.hardsubocr.core.AssPoint(1080.0, 420.0), com.abdulrahman.hardsubocr.core.AssPoint(840.0, 560.0)) } }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_82_hydra() = assShot("land_82_hydra", text = "{\\fs104}" + asked) { vm -> hydra(vm, HydraWay.GRADIENT, red + "\\bord7") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_82_hydra() = assShot("tablet_82_hydra", text = "{\\fs104\\shad12\\4c&H7A3A20&}" + asked) { vm -> hydra(vm, HydraWay.SPECIAL) { it.special = com.abdulrahman.hardsubocr.core.Hydra.Special.DEPTH } }

    // 3.0.64: an example in it, a small phone, what the line comes to as it is written, and a mark put into the line
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_241_hydra_example() = assShot("phone_241_hydra_example", text = asked) { vm -> hydra(vm, HydraWay.GRADIENT, "\\c" + "&H2FD5FF&", "\\bord7", example = true) { it.ed.setText(0, "{\\fs120}أهلًا وسهلًا"); it.ask = it.ask.copy(gradient = com.abdulrahman.hardsubocr.core.Hydra.Gradient.HORIZONTAL) } }
    @Test @Config(qualifiers = "w360dp-h640dp-port-notnight-xhdpi") fun phone_242_hydra_small() = assShot("phone_242_hydra_small", text = asked) { vm -> hydra(vm, HydraWay.CHANGE, red) { it.ask = it.ask.copy(t1 = 300.0, t2 = 1500.0) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_243_hydra_result() = assShot("phone_243_hydra_result", text = asked) { vm -> hydra(vm, HydraWay.TAGS, red) { it.ask = it.ask.copy(place = com.abdulrahman.hardsubocr.core.Hydra.Place.EVERY_WORD) }; rule.onNodeWithText("نص السطر بعد التطبيق").performScrollTo(); waits(500) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_244_hydra_bell() = assShot("phone_244_hydra_bell", text = asked) { vm -> hydra(vm, HydraWay.TAGS, red, shows = TagPage.HYDRA_PLACE) { it.ed.setText(it.shown!!, com.abdulrahman.hardsubocr.core.Hydra.marked(asked, "{•}", 7)); it.ask = it.ask.copy(place = com.abdulrahman.hardsubocr.core.Hydra.Place.BELL) } }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_245_hydra_menu() = assShot("phone_245_hydra_menu", text = asked) { vm -> hydra(vm, HydraWay.TAGS, red); rule.onAllNodesWithContentDescription("خيارات").onLast().performClick(); waits(1_000) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_83_hydra_example() = assShot("land_83_hydra_example", text = asked, film = false) { vm -> hydra(vm, HydraWay.TAGS, blue, example = true) }

    // 3.0.62: the way back from the fonts, frame by frame: to the style's page, and to the tools of the tags
    private fun goesBack() { rule.onAllNodesWithContentDescription("رجوع").onLast().performClick() }
    private fun theFonts() { rule.onNodeWithContentDescription("الخط:", substring = true).performClick() }
    /** Another font of those that are seen in the list: which ones there are is this machine's own. */
    private fun another(vm: MainViewModel) {
        val now = vm.editor.styles.map { it.font.lowercase() }
        val it = vm.fonts.phone.filter { f -> f.name.lowercase() !in now }.sortedByDescending { f -> f.arabic }.first { f -> rule.onAllNodesWithText("\u2068${f.name}\u2069").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("\u2068${it.name}\u2069").onLast().performClick(); waits(1_200)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_208_fonts_shut() = assShot("phone_208_fonts_shut", select = null) {
        stylesOpen("أغنية")
        filmstrip("phone_208_strip_a_out", 14, 32) { theFonts() }; rule.mainClock.autoAdvance = false; waits(900)
        filmstrip("phone_208_strip_b_back", 14, 32) { goesBack() }; rule.mainClock.autoAdvance = false; waits(900); theFonts(); waits(1_500); another(it)
        filmstrip("phone_208_strip_c_chosen", 14, 32) { goesBack() }; rule.mainClock.autoAdvance = false
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_209_fonts_back() = assShot("phone_209_fonts_back", text = tagged) {
        tagsOpen(TagPage.FONT); theFonts(); waits(1_500); another(it)
        filmstrip("phone_209_strip_back", 14, 32) { goesBack() }; rule.mainClock.autoAdvance = false
    }

    /**
     * 3.0.62: a colour of the film for the letters of a line, among the tags: «من الفيديو», and a finger on the film. The colour under it is
     * the line's, and the film stays as it was: neither played nor stopped by the touch.
     */
    private fun fromFilm(name: String, x: Float, y: Float) {
        var player: MpvPlayer? = null
        assShot(name, text = tagged, plays = { player = it }) { vm ->
            fun seen(): Bitmap { val v = rule.activity.window.decorView; return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }
            tagsOpen(TagPage.COLORS)
            val was = vm.editor.cues[283].e.text
            val film = seen().let { it.getPixel((it.width * x).toInt(), (it.height * y).toInt()) }
            rule.onNodeWithText("من الفيديو").performClick(); waits(300)
            rule.onRoot().performTouchInput { down(Offset(width * x - 20f, height * y)) }; waits(100)
            rule.onRoot().performTouchInput { moveBy(Offset(20f, 0f)) }; waits(200)
            org.junit.Assert.assertEquals("it is only being taken", was, vm.editor.cues[283].e.text)
            File("build/shots").mkdirs(); FileOutputStream(File("build/shots/${name}_finger.png")).use { seen().compress(Bitmap.CompressFormat.PNG, 100, it) }
            rule.onRoot().performTouchInput { up() }; org.robolectric.shadows.ShadowLooper.idleMainLooper(); waits(600)
            val now = vm.editor.cues[283].e.text
            org.junit.Assert.assertNotEquals("a colour of the film is the line's", was, now)
            org.junit.Assert.assertFalse("and it is taken once", vm.tags.picking)
            val given = Regex("\\\\1?c&H([0-9A-F]{6})&").findAll(now).map { m -> m.groupValues[1].let { listOf(it.substring(4, 6), it.substring(2, 4), it.substring(0, 2)).map { h -> h.toInt(16) } } }.toList()
            val want = listOf(film shr 16 and 0xFF, film shr 8 and 0xFF, film and 0xFF)
            org.junit.Assert.assertTrue("$want is among $given", given.any { g -> g.indices.all { k -> kotlin.math.abs(g[k] - want[k]) <= 6 } })
            org.junit.Assert.assertTrue("the film stands as it stood", player!!.paused)
            val hex = rule.onNodeWithContentDescription("رمز اللون").fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text
            org.junit.Assert.assertEquals("the panel says it too", given.map { g -> g.joinToString("") { "%02X".format(it) } }.first(), hex)
        }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_210_tags_from_film() = fromFilm("phone_210_tags_from_film", 0.30f, 0.29f)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_72_tags_from_film() = fromFilm("land_72_tags_from_film", 0.22f, 0.4f)

    // 3.0.62: the subtitles inside the film: over an empty list, among the tools, of a film chosen as a subtitle
    private fun inside(vm: MainViewModel, now: Int? = null) {
        fun one(k: Int, f: com.abdulrahman.hardsubocr.core.SubFormat?, codec: String, lang: String, title: String, default: Boolean, count: Int?, sample: String?, forced: Boolean = false, hearing: Boolean = false) = FilmSubs.One(k, f, f == null, codec, lang, title, default, forced, hearing, false, count, sample)
        val all = listOf(
            one(3, com.abdulrahman.hardsubocr.core.SubFormat.ASSA, "S_TEXT/ASS", "ar", "", true, 412, "هل رأيت إلى أين ذهب؟"), one(4, com.abdulrahman.hardsubocr.core.SubFormat.ASSA, "S_TEXT/ASS", "en", "Signs & Songs", false, 96, "The Winter Station", forced = true),
            one(5, com.abdulrahman.hardsubocr.core.SubFormat.SUBRIP, "S_TEXT/UTF8", "en", "", false, 398, "Did you see where he went?", hearing = true), one(6, null, "S_HDMV/PGS", "ja", "", false, null, null)
        )
        vm.filmSubs.preview(android.net.Uri.parse("content://sample/film.mp4"), all, all.firstOrNull { it.index == now }, 0.34f)
    }
    private fun emptyShot(name: String, now: Int? = null, act: (MainViewModel) -> Unit = {}) = assShot(name, select = null, look = null, set = { ed -> ed.openVideoOnly(android.net.Uri.parse("content://sample/film.mp4"), "الحلقة 12.mkv") }, first = { inside(it, now) }) { act(it); rule.mainClock.advanceTimeBy(600) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_218_film_subs() = emptyShot("phone_218_film_subs")
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_219_film_subs_read() = emptyShot("phone_219_film_subs_read", now = 5)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_78_film_subs() = emptyShot("land_78_film_subs")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_81_film_subs() = emptyShot("tablet_81_film_subs")
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_220_film_subs_tool() = assShot("phone_220_film_subs_tool", select = null, first = { inside(it) }) { openMenu(); rule.onAllNodesWithText("الترجمات المضمّنة").onLast().performClick(); waits(1_200) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_221_film_subs_menu() = assShot("phone_221_film_subs_menu", select = null, first = { inside(it) }) { openMenu(); waits(600) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_79_film_subs_tool() = assShot("land_79_film_subs_tool", select = null, first = { inside(it) }) { openMenu(); rule.onAllNodesWithText("الترجمات المضمّنة").onLast().performClick(); waits(1_200) }

    // 3.0.62: the storage of styles, taken in from a file and given out as one
    private val stored: (MainViewModel) -> Unit = { v ->
        val c = com.abdulrahman.hardsubocr.core.AssColor
        val own = com.abdulrahman.hardsubocr.core.AssStyle(name = "حوار", font = "Arial", size = 72.0, bold = true, outlineWidth = 3.0, marginV = 54)
        v.styleShelf.put(listOf(own, own.copy(name = "أغنية", italic = true, primary = c.of(0xC9, 0xF0, 0xFF), outline = c.of(0x16, 0x4A, 0x7A)), own.copy(name = "لافتة", size = 60.0, primary = c.of(0x23, 0x2A, 0x33), outline = c.of(0xF4, 0xF1, 0xE6))))
    }
    private fun storageOpen() { stylesOpen(); rule.onNodeWithText("المخزن", substring = true).performClick(); waits(900) }
    private fun storageMenu(row: String) { rule.onAllNodesWithContentDescription("خيارات").onLast().performClick(); waits(900); rule.onAllNodesWithText(row).onLast().performClick(); waits(900) }
    /** A file is picked, as the phone's own page of files gives it back. */
    private fun picked(name: String, text: String) {
        val f = File(File.createTempFile("pick", "").let { it.delete(); it.mkdirs(); it }, name).apply { writeText(text) }
        val phone = org.robolectric.Shadows.shadowOf(rule.activity)
        val asks = phone.nextStartedActivityForResult.intent
        rule.runOnUiThread { phone.receiveResult(asks, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(f))) }
        val until = System.currentTimeMillis() + 8_000
        while (rule.onAllNodesWithText("استيراد الأنماط").fetchSemanticsNodes().isEmpty() && System.currentTimeMillis() < until) { Thread.sleep(30); org.robolectric.shadows.ShadowLooper.idleMainLooper(); waits(60) }
        waits(1_200)
    }
    private fun catalog(): String { val c = com.abdulrahman.hardsubocr.core.AssColor; val a = com.abdulrahman.hardsubocr.core.AssStyle(name = "Main", font = "Trebuchet MS", size = 52.0, outlineWidth = 2.4)
        return listOf(a, a.copy(name = "Main - Top", alignment = 8), a.copy(name = "Thoughts", italic = true), a.copy(name = "OP Romaji", primary = c.of(0xFF, 0xE0, 0x8A)), a.copy(name = "Sign", size = 40.0, primary = c.of(0x23, 0x2A, 0x33), outline = c.of(0xF4, 0xF1, 0xE6))).joinToString("\n") }
    private fun project(): String { val c = com.abdulrahman.hardsubocr.core.AssColor; val a = com.abdulrahman.hardsubocr.core.AssStyle(name = "حوار", font = "Arial", size = 48.0, bold = true)
        return "[Script Info]\nPlayResX: 1280\nPlayResY: 720\n\n[V4+ Styles]\n${com.abdulrahman.hardsubocr.core.AssStyle.FORMAT}\n" + listOf(a, a.copy(name = "أغنية", italic = true, primary = c.of(0xFF, 0xD0, 0xE8)), a.copy(name = "ملاحظة", size = 36.0, alignment = 8)).joinToString("\n") + "\n\n[Events]\n" }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_213_storage_menu() = assShot("phone_213_storage_menu", select = null, first = stored) { storageOpen(); rule.onAllNodesWithContentDescription("خيارات").onLast().performClick(); waits(1_200) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_214_storage_from_sty() = assShot("phone_214_storage_from_sty", select = null, first = stored) { storageOpen(); storageMenu("استيراد من ملف"); picked("Series 2019.sty", catalog()); windowsShot("phone_214_storage_from_sty_window") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_215_storage_from_ass() = assShot("phone_215_storage_from_ass", select = null, first = stored) { storageOpen(); storageMenu("استيراد من ملف"); picked("الحلقة 03.ass", project()); windowsShot("phone_215_storage_from_ass_window") }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_216_storage_out() = assShot("phone_216_storage_out", select = null, first = stored) { storageOpen(); storageMenu("تصدير المخزن"); org.robolectric.shadows.ShadowLooper.idleMainLooper(); waits(900); windowsShot("phone_216_storage_out_window") }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_76_storage_from_sty() = assShot("land_76_storage_from_sty", select = null, first = stored) { storageOpen(); storageMenu("استيراد من ملف"); picked("Series 2019.sty", catalog()); windowsShot("land_76_storage_from_sty_window") }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_77_storage_out() = assShot("land_77_storage_out", select = null, first = stored) { storageOpen(); storageMenu("تصدير المخزن"); org.robolectric.shadows.ShadowLooper.idleMainLooper(); waits(900); windowsShot("land_77_storage_out_window") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_80_storage_from_ass() = assShot("tablet_80_storage_from_ass", select = null, first = stored) { storageOpen(); storageMenu("استيراد من ملف"); picked("الحلقة 03.ass", project()); windowsShot("tablet_80_storage_from_ass_window") }
    /** The list of the storages, out of its row and back into it. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_217_storages() = assShot("phone_217_storages", select = null, first = { v -> v.styleShelf.create("Series 2019"); v.styleShelf.create("Movies"); v.styleShelf.open(com.abdulrahman.hardsubocr.data.StyleShelf.FIRST); stored(v) }) {
        storageOpen()
        filmstrip("phone_217_strip_a_out", 14, 32) { rule.onNodeWithContentDescription("المخزن:", substring = true).performClick() }; rule.mainClock.autoAdvance = false; waits(900)
        filmstrip("phone_217_strip_b_back", 14, 32) { rule.onAllNodesWithText("Movies").onLast().performClick() }; rule.mainClock.autoAdvance = false
    }

    // 3.0.62: every line says its style, and its times are those its file has
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_211_script_lines() = assShot("phone_211_script_lines", select = null)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_212_script_line_open() = assShot("phone_212_script_line_open")
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_73_script_lines() = assShot("land_73_script_lines", select = null)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_74_script_line_open() = assShot("land_74_script_line_open")
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_75_script_no_film() = assShot("land_75_script_no_film", film = false)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_79_script_lines() = assShot("tablet_79_script_lines")

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_62_styles() = assShot("land_62_styles", select = null) { stylesOpen() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_63_style() = assShot("land_63_style", select = null) { stylesOpen("أغنية") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_72_styles() = assShot("tablet_72_styles") { stylesOpen() }
    // SRT or ASS, on the start page and beside the file's name
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_180_work_as() = shot("phone_180_work_as", Tab.EDITOR, doneImages, setup = { it.chooseEditorAss(true) })
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_181_format() = shot("phone_181_format", Tab.EDITOR, setup = { openEditor(it, null) }) { rule.onNodeWithContentDescription("صيغة الترجمة: SRT").performClick(); waits(1_200) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_182_ass_list() = assShot("phone_182_ass_list", select = null) { openMenu() }

    /** A font brought to the app from a file, which the script takes along; into the folder of the view model's own Application (that of the first test). */
    private fun fontOfHisOwn(vm: MainViewModel): String {
        val all = File(System.getenv("HSOCR_PHONE_FONTS") ?: "/usr/share/fonts").walkTopDown().toList()
        val from = all.firstOrNull { it.name.startsWith("NotoNaskhArabic-") && it.name.endsWith("Bold.ttf") } ?: all.first { it.name == "DejaVuSans.ttf" }
        val to = File(vm.getApplication<android.app.Application>().filesDir, "fonts").apply { mkdirs() }
        from.copyTo(File(to, from.name), true)
        com.abdulrahman.hardsubocr.data.FontShelf.phones = emptyList()
        return com.abdulrahman.hardsubocr.core.FontNames.of(from.path).first().family
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_184_font_attached() {
        var family = ""; var folder: File? = null
        try { assShot("phone_184_font_attached", select = null, first = { family = fontOfHisOwn(it); folder = File(it.getApplication<android.app.Application>().filesDir, "fonts") }, set = { ed -> ed.editStyle("أغنية", ed.styles.first { it.name == "أغنية" }.copy(font = family)) }) { vm ->
            stylesOpen("أغنية"); rule.runOnUiThread { vm.attachFont(family, true) }
            for (k in 0 until 200) { rule.runOnUiThread { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }; rule.mainClock.advanceTimeBy(60); Thread.sleep(20); if (vm.fonts.inside.isNotEmpty() && k > 40) break }
            check(vm.fonts.inside.isNotEmpty()); rule.mainClock.advanceTimeBy(900)
        } } finally { folder?.listFiles()?.forEach { it.delete() } }
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_68_script_tools() = assShot("land_68_script_tools", text = tagged) { openMenu() }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_75_script_tools() = assShot("tablet_75_script_tools", text = tagged)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_76_script_tools_upright() = assShot("tablet_76_script_tools_upright", text = tagged) { openMenu() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_60_tags() = assShot("land_60_tags", text = tagged) { tagsOpen() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_61_tags_place() = assShot("land_61_tags_place", text = "{\\pos(960,300)}" + tagged) { tagsOpen(TagPage.PLACE) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_70_tags() = assShot("tablet_70_tags", text = tagged) { tagsOpen() }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_71_tags_colors() = assShot("tablet_71_tags_colors", text = tagged) { tagsOpen(TagPage.COLORS) }

    // ------------------------------------------------------------------ 3.0.56: the grip at a long list's side

    private val grip get() = rule.onNode(androidx.compose.ui.test.hasContentDescription("شريط التنقل السريع"))
    /** The grip taken and pulled down by [dp]. */
    private fun pulled(dp: Float) {
        rule.mainClock.autoAdvance = false
        grip.performTouchInput { down(center) }
        repeat(30) { grip.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, (dp / 30).dp.toPx())) }; rule.mainClock.advanceTimeByFrame() }
        repeat(24) { rule.mainClock.advanceTimeByFrame() }
    }
    private val longSubtitle: (MainViewModel) -> Unit = { it.editor.previewForTest("الحلقة 12", filmLines, emptyList(), null) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_126_list_grip() = shot("phone_126_list_grip", Tab.EDITOR, setup = longSubtitle) { pulled(330f) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_127_list_grip_rest() = shot("phone_127_list_grip_rest", Tab.EDITOR, setup = longSubtitle)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_24_list_grip() = shot("land_24_list_grip", Tab.EDITOR, setup = longSubtitle) { pulled(120f) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_53_list_grip() = shot("tablet_53_list_grip", Tab.EDITOR, setup = longSubtitle) { pulled(300f) }

    /** 3.0.58: one of the films of old works, which the phone itself does not read: the same is known of it. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_144_old_film() =
        shot("phone_144_old_film", Tab.EXTRACT, look = graphiteLight, setup = { vm ->
            vm.showFilmForTest("الحلقة 9.avi", com.abdulrahman.hardsubocr.video.VideoInfo(1_437_000_000L, 640, 480, 0, 23.976f, "ffmpeg/mpeg4", com.abdulrahman.hardsubocr.core.FrameRate.Found(24_000 / 1001.0, true), 183_500_000L, called = "XviD"))
        }) {
            rule.onNodeWithText("المصدر").performClick()
            rule.mainClock.advanceTimeBy(1_500)
        }

    /** 3.0.55: a film chosen: its kind after its name, its measures in their order; 3.0.56: each on a tag of its own. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_34b_film_chosen() =
        shot("phone_34b_film_chosen", Tab.EXTRACT, setup = { vm ->
            vm.showFilmForTest("مسلسل البئر المظلم الحلقة 1.mp4", com.abdulrahman.hardsubocr.video.VideoInfo(7_749_000_000L, 1920, 1080, 0, 25f, "video/avc", com.abdulrahman.hardsubocr.core.FrameRate.Found(25.0, true), 1_914_000_000L))
        }) {
            if (rule.onAllNodesWithText("حفظ الصور فقط").fetchSemanticsNodes().isEmpty()) {
                rule.onNodeWithText("المصدر").performClick()
                rule.mainClock.advanceTimeBy(1_500)
            }
            rule.onNodeWithText("حفظ الصور فقط").performScrollTo()
            rule.mainClock.advanceTimeBy(1_500)
        }

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_8_home() = shot("land_8_home", Tab.EXTRACT)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_10_upright_home() = shot("tablet_10_upright_home", Tab.EXTRACT)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-notnight-xhdpi") fun tablet_11_home_light() = shot("tablet_11_home_light", Tab.EXTRACT, setup = folderChosen)

    private fun roiShot(name: String, second: Boolean = false, scrollTo: String? = null, held: Float? = null, act: (MainViewModel) -> Unit = {}) {
        val model = arrayOfNulls<MainViewModel>(1)
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    model[0] = vm
                    if (held != null) androidx.compose.runtime.remember(vm) { SceneFrames().also { vm.framesForTest = it } }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        val info = com.abdulrahman.hardsubocr.video.VideoInfo(2_532_000_000L, 1920, 1080, 0, 23.976f, "video/avc")
                        vm.showPreviewForTest(sampleFrame(1280, 720, second = second), info, List(8) { sampleFrame(356, 200, it * 12) }, 755_340_000L)
                        // (the settings of the test before it stay: its regions go)
                        while (vm.regions.size > 1) vm.removeRegion(1)
                        vm.setRoi(com.abdulrahman.hardsubocr.data.RoiRect.DEFAULT, persist = true)
                        vm.chooseDarkLines(false); vm.chooseWanted(com.abdulrahman.hardsubocr.data.Wanted.DIALOGUE)
                        act(vm)
                    }
                    RoiScreen(vm, onBack = {})
                }
            }
        }
        rule.waitForIdle()
        // (the letters the engine sees are found away from the screen's thread)
        for (k in 0 until 120) { if (model[0]?.sight?.letters != null) break; Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        if (scrollTo != null) {
            rule.onNodeWithText(scrollTo, substring = true).performScrollTo()
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
        }
        if (held != null) {
            // a finger stays on the playhead until the strip opens, then goes on by [held] of its width
            val strip = rule.onNode(androidx.compose.ui.test.hasContentDescription("الوقت في الفيديو"))
            // (it never rests while a finger holds it open: its time goes on by hand)
            rule.mainClock.autoAdvance = false
            strip.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.2983f, height / 2f)) }
            repeat(56) { rule.mainClock.advanceTimeByFrame() }
            for (k in 1..12) { strip.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(width * held / 12, 0f)) }; rule.mainClock.advanceTimeByFrame() }
            repeat(30) { rule.mainClock.advanceTimeByFrame() }
        }
        val view = rule.activity.window.decorView
        val bmp = runCatching { hardwareShot(view) }.getOrElse {
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b -> view.draw(android.graphics.Canvas(b)) }
        }
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cut("$name@own")
    }

    /** The region screen: picture with grips, the edges in numbers, presets, the timeline strip and steps. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_11_region() = roiShot("phone_11_region")

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_6_region() = roiShot("land_6_region")
    // 3.0.60: what is looked for beside the light lines
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_11h_region_wanted() = roiShot("phone_11h_region_wanted", scrollTo = "ما يراه المحرك") { it.chooseDarkLines(true); it.chooseWanted(com.abdulrahman.hardsubocr.data.Wanted.BOTH) }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_6d_region_wanted() = roiShot("land_6d_region_wanted", scrollTo = "نص داكن على خلفية فاتحة") { it.chooseWanted(com.abdulrahman.hardsubocr.data.Wanted.BOTH) }

    /** 3.0.55: the time strip held open: a few seconds, a mark for every frame, the frame under the playhead over the picture. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_11f_region_time_open() = roiShot("phone_11f_region_time_open", held = 0.2f)
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_6c_region_time_open() = roiShot("land_6c_region_time_open", held = 0.2f)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_15_region_time_open() = roiShot("tablet_15_region_time_open", held = 0.15f)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-notnight-xhdpi") fun tablet_16_region_upright() = roiShot("tablet_16_region_upright")
    @Test @Config(qualifiers = "w360dp-h640dp-port-notnight-xhdpi") fun phone_11g_region_small() = roiShot("phone_11g_region_small")

    /** 3.0.51: a second region for a second character's lines at the top; the one being set, and the other beside it. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_11b_regions() =
        roiShot("phone_11b_regions", second = true) { it.addRegion() }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_11c_regions_light() =
        roiShot("phone_11c_regions_light", second = true) { it.addRegion(); it.selectRegion(0) }

    /** Two regions that share a strip of the picture: said. */
    @Test @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi") fun phone_11d_regions_crossed() =
        roiShot("phone_11d_regions_crossed", second = true) {
            it.addRegion(); it.addRegion()
            it.setRoi(com.abdulrahman.hardsubocr.data.RoiRect(0.02f, 0.50f, 0.98f, 0.80f), persist = true)
        }

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_6b_regions() =
        roiShot("land_6b_regions", second = true) { it.addRegion() }

    /** 3.0.51: two lines of one moment on the editor's video, each at its place; 3.0.61: and a text of the picture itself in the middle. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_11e_two_lines_on_video() {
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(androidx.compose.ui.graphics.Color(0xFF37474F))) {
                        SubtitleLayer("نعم، أنا قادمة حالًا.", SubtitleLook(vm.s), editable = false, ghost = null, onTap = {}, rtl = true, top = "{\\an8}هل سمعتم ما قالاه؟", middle = "{\\an5}الحلقة التاسعة")
                    }
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = runCatching { hardwareShot(view) }.getOrElse {
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b -> view.draw(android.graphics.Canvas(b)) }
        }
        FileOutputStream(File(File("build/shots").apply { mkdirs() }, "phone_11e_two_lines_on_video.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * The window as the phone's renderer draws it (3.0.57: through PixelCopy, which has Robolectric set the renderer up; asked for by
     * hand it gave no frame, and every picture was a software canvas's): render nodes and blurs included. The glass's own shader is
     * the one thing Robolectric cannot apply: the glass here is the plainer one of older phones.
     */
    private fun hardwareShot(view: android.view.View): Bitmap {
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var said = -1
        android.view.PixelCopy.request(rule.activity.window, b, { said = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        check(said == android.view.PixelCopy.SUCCESS) { "PixelCopy says $said" }
        return b
    }

    // phone held upright (1080 × 2340, dark)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_1_extract() = shot("phone_1_extract", Tab.EXTRACT)

    /** Video source: «استخراج كامل» (two stages, the engine named) next to «حفظ الصور فقط». */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_12_video_stages() {
        shot("phone_12_video_stages", Tab.EXTRACT) {
            // the tile is further down the lazy list since 3.0.14's Lens panel grew: bring it in first;
            // its own click action: a touch there may land on the floating start button
            rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("اكتشاف تلقائي للترجمة"))
            rule.mainClock.advanceTimeBy(500)
            rule.onNodeWithText("اكتشاف تلقائي للترجمة").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            rule.mainClock.advanceTimeBy(1_000)
            // the option is at the end of the extract tab (a lazy list): scroll it to its end
            rule.onAllNodes(hasScrollToNodeAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
            rule.mainClock.advanceTimeBy(1_000)
        }
    }
    /** 3.0.61: what is taken from the film: its dialogue, the texts of the picture itself, or both; and those texts' own mark. */
    private fun wantedShot(name: String, wanted: com.abdulrahman.hardsubocr.data.Wanted, to: String = "المطلوب استخراجه", light: Boolean = false, top: Boolean = false) = shot(
        name, Tab.EXTRACT, look = (if (light) com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT else com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK) to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE,
        setup = { vm ->
            vm.chooseSource(com.abdulrahman.hardsubocr.data.SourceMode.VIDEO); vm.chooseVideoMode(com.abdulrahman.hardsubocr.data.VideoMode.FRAMES_AND_TEXT)
            vm.showFilmForTest("الحلقة 9.avi", com.abdulrahman.hardsubocr.video.VideoInfo(1_437_000_000L, 704, 528, 0, 29.97f, "ffmpeg/mpeg4"))
            while (vm.regions.size > 1) vm.removeRegion(1); vm.setRoi(com.abdulrahman.hardsubocr.data.RoiRect.DEFAULT, persist = true); vm.chooseWanted(wanted); vm.chooseTextsInMiddle(true)
            if (top) vm.addRegion()
        }
    ) {
        if (rule.onAllNodesWithText(to).fetchSemanticsNodes().isEmpty()) { rule.onNodeWithText("المصدر").performClick(); rule.mainClock.advanceTimeBy(1_500) }
        rule.onNodeWithText("بعد تحليل الفيديو").performScrollTo(); rule.mainClock.advanceTimeBy(1_500)
        // (and up, clear of the buttons over the page's foot)
        rule.onRoot().performTouchInput { swipe(Offset(width * 0.3f, height * 0.6f), Offset(width * 0.3f, height * 0.38f), 600) }; rule.mainClock.advanceTimeBy(1_500)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_12b_wanted_dialogue() = wantedShot("phone_12b_wanted_dialogue", com.abdulrahman.hardsubocr.data.Wanted.DIALOGUE)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_12e_wanted_dialogue_and_top() = wantedShot("phone_12e_wanted_dialogue_and_top", com.abdulrahman.hardsubocr.data.Wanted.DIALOGUE, top = true)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_12c_wanted_texts() = wantedShot("phone_12c_wanted_texts", com.abdulrahman.hardsubocr.data.Wanted.TEXTS)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_12d_wanted_both() = wantedShot("phone_12d_wanted_both", com.abdulrahman.hardsubocr.data.Wanted.BOTH, light = true)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_12c_wanted_both() = wantedShot("land_12c_wanted_both", com.abdulrahman.hardsubocr.data.Wanted.BOTH)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_12c_wanted_both() = wantedShot("tablet_12c_wanted_both", com.abdulrahman.hardsubocr.data.Wanted.BOTH)

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_2_running() = shot("phone_2_running", Tab.PROCESS, running)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_3_done() = shot("phone_3_done", Tab.PROCESS, done)
    // ------------------------------------------------------------------ 3.0.56: the log in a panel of its own

    private val said = listOf("سأنتقل إلى منزل أمي أسماء", "لماذا أتيت إلى هنا إذا يا سيدة فردا؟", "ولن أبيعكم الأرض", "سأستقر في كاراكويو", "وقلنا إن هذا هو المكان الأنسب للانتظار", "ليس لدينا أي عمل في الطابو", "- ماذا تعنين بلا عمل؟\n- أعني ما قلت", "هل اتصلت به؟")
    /** As long as a log is kept. */
    private val longLog = List(400) { k ->
        val at = 7_612_000L - k * 3_140L
        fun t(ms: Long) = String.format(java.util.Locale.US, "%d_%02d_%02d_%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
        val name = t(at) + "__" + t(at + 1_900)
        LogLine(5_000L - k, when {
            k % 23 == 3 -> "○ $name  —  لا توجد ترجمة"
            k % 57 == 9 -> "↻ $name  —  إعادة المحاولة بعد 4 ث (429)"
            k % 91 == 12 -> "✖ $name  —  انتهت مهلة الاتصال"
            else -> "✓ $name  ←  " + said[k % said.size].replace('\n', ' ')
        })
    }
    private val runningLong = JobState.Running(running.progress.copy(title = "مسلسل البئر المظلم الحلقة 1", log = longLog, phase = "المرحلة 2 من 2 · قراءة النصوص بـ Google Lens", retries = 0))
    private val doneLong = JobState.Done(
        outputs = listOf(done.outputs[0].let { JobOutput("مسلسل البئر المظلم الحلقة 1", it.uri, List(1990) { k -> SubEntry(k * 3_000L, k * 3_000L + 2_000, "سطر") }, savedIn = "Videos", folderForSave = null) }),
        stopped = false, elapsedSec = 231.0, summary = "تم إنشاء 1,990 مقطع ترجمة"
    )
    private val sandLight = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT to com.abdulrahman.hardsubocr.ui.theme.Design.SAND
    private fun afterJob(vm: MainViewModel) { vm.lastLog = longLog }
    private fun logMoved(by: Float) {
        rule.onAllNodes(hasScrollToNodeAction()).onLast().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
        rule.mainClock.advanceTimeBy(900)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_2b_running_long_log() = shot("phone_2b_running_long_log", Tab.PROCESS, runningLong, look = sandLight, bars = true)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_2c_log_moved() = shot("phone_2c_log_moved", Tab.PROCESS, runningLong, look = sandLight, bars = true) { logMoved(4_000f) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_2d_log_folded() = shot("phone_2d_log_folded", Tab.PROCESS, runningLong, bars = true) {
        rule.onNodeWithText("سجل العمليات", substring = true, useUnmergedTree = true).assertExists()
        rule.onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasContentDescription("نسخ السجل")) or androidx.compose.ui.test.hasText("سجل العمليات", substring = true)).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(1_200)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_3b_done_long_log() = shot("phone_3b_done_long_log", Tab.PROCESS, doneLong, look = sandLight, bars = true, setup = ::afterJob)
    @Test @Config(qualifiers = "w360dp-h640dp-port-night-xhdpi") fun phone_7b_small_long_log() = shot("phone_7b_small_long_log", Tab.PROCESS, runningLong, bars = true)
    @Test @Config(qualifiers = "w360dp-h640dp-port-night-xhdpi") fun phone_7c_small_log_moved() = shot("phone_7c_small_log_moved", Tab.PROCESS, runningLong, bars = true) {
        // a finger on the log first brings the whole panel in, then its lines move
        rule.onRoot().performTouchInput { val x = width / 2f; down(androidx.compose.ui.geometry.Offset(x, height * 0.74f)); for (k in 1..12) moveBy(androidx.compose.ui.geometry.Offset(0f, -px(24).toFloat())); up() }
        rule.mainClock.advanceTimeBy(1_200)
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_4b_running_long_log() = shot("land_4b_running_long_log", Tab.PROCESS, runningLong, look = sandLight, bars = true) { logMoved(2_000f) }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_4_idle() = shot("phone_4_idle", Tab.PROCESS)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_5_settings() = shot("phone_5_settings", Tab.SETTINGS)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_6_extract_light() = shot("phone_6_extract_light", Tab.EXTRACT)
    @Test @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi") fun phone_7_small_running() = shot("phone_7_small_running", Tab.PROCESS, runningImages)

    /** The tab bar's lens held and dragged halfway from the first tab toward the second. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_8_lens_held() = shot("phone_8_lens_held", Tab.EXTRACT) {
        val a = rule.onNodeWithText("الاستخراج").fetchSemanticsNode().boundsInRoot.center
        val b = rule.onNodeWithText("المعالجة").fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput {
            down(a)
            for (i in 1..8) moveTo(a + (b - a) * (i / 16f))
        }
        rule.mainClock.advanceTimeBy(600)
    }

    /** A settings page: options, segmented control, switches. */
    /** About: the dedication to «استخراج الترجمة» above the credits. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_13_about() = shot("phone_13_about", Tab.SETTINGS) {
        rule.onNodeWithText("حول التطبيق").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(1_500)
        // the dedication opens the community's Telegram link
        rule.onNodeWithText("مُهدى إلى مجتمع «استخراج الترجمة» على تيليجرام").performSemanticsAction(SemanticsActions.OnClick)
        val opened = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity
        org.junit.Assert.assertEquals(android.content.Intent.ACTION_VIEW, opened?.action)
        org.junit.Assert.assertEquals("https://t.me/+VmmcTEGcuRwlUc-X", opened?.dataString)
        rule.mainClock.advanceTimeBy(500)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_17_done_images() = shot("phone_17_done_images", Tab.PROCESS, doneImages)

    /** «حذف» turns the row into its confirmation. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_17b_done_images_confirm() = shot("phone_17b_done_images_confirm", Tab.PROCESS, doneImages) {
        rule.onNodeWithText("صور الترجمة").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("حذف 612 صورة نهائيًا؟").assertExists()
    }

    /** 3.0.52: a job that saved the pictures only offers to read them. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_17c_saved_images() = shot(
        "phone_17c_saved_images", Tab.PROCESS,
        JobState.Done(
            listOf(
                JobOutput(
                    "الحلقة 12_RGBImages", null, emptyList(), "Subtitles/الحلقة 12_RGBImages", null,
                    info = "تم حفظ 612 صورة ترجمة في: Subtitles/الحلقة 12_RGBImages\nلاستخراج النص لاحقًا: اختر «مجلد صور» وحدد هذا المجلد.", imagesSaved = 612,
                    savedImages = com.abdulrahman.hardsubocr.data.FolderRef(Uri.parse("content://test/tree/x"), "x", "الحلقة 12_RGBImages")
                )
            ),
            stopped = false, elapsedSec = 341.0, summary = "تم حفظ 612 صورة ترجمة"
        )
    ) { rule.onNodeWithText("قراءة النص من هذه الصور").assertExists() }

    /** First run (3.0.13): the card that asks for what keeps a job running with the screen off. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_14_background_card() = shot("phone_14_background_card", Tab.EXTRACT, bgCard = true) {
        rule.onNodeWithText("الاستخراج والشاشة مطفأة").assertExists()
        // «لاحقًا» puts it away for good
        rule.onNodeWithText("لاحقًا").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("الاستخراج والشاشة مطفأة").assertDoesNotExist()
    }

    /** The card before «لاحقًا», for the picture. */
    @Test @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi") fun phone_14b_background_card_small() = shot("phone_14b_background_card_small", Tab.EXTRACT, bgCard = true)

    /**
     * «منخفض» in the thinking-level segment on a narrow phone with large text: it broke «منخف/ض» on
     * some phones (3.0.13 FitLabel: no swash, then a smaller size, never a broken word).
     */
    @Test @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi") fun phone_16_thinking_large_text() =
        shot("phone_16_thinking_large_text", Tab.EXTRACT, fontScale = 1.3f, setup = { it.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.GEMINI) }) {
            rule.onNodeWithText("مستوى التفكير").performScrollTo()
            // past the floating bar: the segment and its hint in the middle of the screen
            rule.onAllNodes(hasScrollToNodeAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 900f) }
            rule.mainClock.advanceTimeBy(1_000)
        }

    /** Settings → العمل في الخلفية: the two checks, the maker's own switch, keeping the screen on. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_15_settings_background() = shot("phone_15_settings_background", Tab.SETTINGS) {
        rule.onNodeWithText("العمل في الخلفية").performClick()
        rule.mainClock.advanceTimeBy(1_500)
        // «استثناء» asks the system to exempt the app from battery optimisation
        rule.onNodeWithText("استثناء").performClick()
        val asked = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity
        org.junit.Assert.assertEquals(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, asked?.action)
        rule.mainClock.advanceTimeBy(500)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_9_settings_video() = shot("phone_9_settings_video", Tab.SETTINGS) {
        rule.onNodeWithText("الفيديو").performClick()
        rule.mainClock.advanceTimeBy(1_500)
    }

    /** 3.0.34: Settings → الفيديو, scrolled to the processor cards: the fast engine (Rust) switch. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_53_settings_rust() = shot("phone_53_settings_rust", Tab.SETTINGS) {
        rule.onNodeWithText("الفيديو").performClick()
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText("قياس السرعة", substring = true).performScrollTo()
        rule.mainClock.advanceTimeBy(1_000)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_10_settings_video_light() = shot("phone_10_settings_video_light", Tab.SETTINGS) {
        rule.onNodeWithText("الفيديو").performClick()
        rule.mainClock.advanceTimeBy(1_500)
    }

    // phone on its side (2340 × 1080, dark)
    @Test @Config(qualifiers = "w834dp-h380dp-land-night-xxhdpi") fun land_9_extract_834() = shot("land_9_extract_834", Tab.EXTRACT)

    @Test @Config(qualifiers = "w834dp-h380dp-land-night-xxhdpi") fun land_10_settings_834() = shot("land_10_settings_834", Tab.SETTINGS)

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_1_extract() = shot("land_1_extract", Tab.EXTRACT)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_2_running() = shot("land_2_running", Tab.PROCESS, running)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_3_settings() = shot("land_3_settings", Tab.SETTINGS)

    // tablet (2560 × 1600 on its side, 1600 × 2560 upright)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_1_extract() = shot("tablet_1_extract", Tab.EXTRACT)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_2_running() = shot("tablet_2_running", Tab.PROCESS, running)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_3_done() = shot("tablet_3_done", Tab.PROCESS, done)
    @Test @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi") fun tablet_4_settings() = shot("tablet_4_settings", Tab.SETTINGS)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_5_upright_running() = shot("tablet_5_upright_running", Tab.PROCESS, running)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_6_upright_extract() = shot("tablet_6_upright_extract", Tab.EXTRACT)
    /** Settings on a phone on its side, both panes scrolled: the bars above them stay clear (3.0.0 drew dark boxes). */
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_5_settings_scrolled() = shot("land_5_settings_scrolled", Tab.SETTINGS) {
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.35f, durationMillis = 400) }
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.3f, height * 0.85f))
            for (i in 1..10) moveTo(Offset(width * 0.3f, height * (0.85f - 0.05f * i)))
            up()
        }
        rule.mainClock.advanceTimeBy(1_000)
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-notnight-xxhdpi") fun land_4_running_light() = shot("land_4_running_light", Tab.PROCESS, running)

    // ------------------------------------------------------------------ 3.0.45: the guided setup, the screen's rate

    /**
     * The guided setup (SetupFlow.kt) at [step], on its own as it opens over the app. (The
     * native library does not load under Robolectric, and the pictures show the phone's choices.
     */
    private fun setupShot(name: String, step: Int, light: Boolean = false, before: (() -> Unit)? = null) {
        JobManager.preview(JobState.Idle)
        com.abdulrahman.hardsubocr.ui.theme.Appearance.mode =
            if (light) com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT else com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM
        com.abdulrahman.hardsubocr.ui.theme.Appearance.design = com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE
        com.abdulrahman.hardsubocr.ui.theme.Appearance.black = false
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    androidx.compose.runtime.remember(vm) { vm.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.LENS); true }
                    SetupFlow(vm, onClose = {}, startStep = step)
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        if (before != null) {
            before()
            rule.waitForIdle()
        }
        val view = rule.activity.window.decorView
        val bmp = runCatching { hardwareShot(view) }.getOrElse {
            println("hardware capture failed for $name: $it — software drawing")
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b -> view.draw(android.graphics.Canvas(b)) }
        }
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        com.abdulrahman.hardsubocr.ui.theme.Appearance.mode = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_80_setup_processing() = setupShot("phone_80_setup_processing", 0)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_81_setup_merge() = setupShot("phone_81_setup_merge", 1)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_82_setup_images() = setupShot("phone_82_setup_images", 2)
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_83_setup_done() = setupShot("phone_83_setup_done", 3)
    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_84_setup_light() = setupShot("phone_84_setup_light", 0, light = true)
    /** The merge step with «بلا دمج» chosen: the example's file gets the four images as they are. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_85_setup_merge_none() = setupShot("phone_85_setup_merge_none", 1) {
        rule.onAllNodesWithText("بلا دمج")[0].performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(1_500)
    }
    /** The processing step scrolled on, to its last card: the GPU's two tiles and its test. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_86_setup_processing_gpu() = setupShot("phone_86_setup_processing_gpu", 0) {
        rule.onNodeWithText("قياس السرعة", substring = true).performScrollTo()
        rule.mainClock.advanceTimeBy(800)
    }
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_30_setup_processing() = setupShot("land_30_setup_processing", 0)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_31_setup_merge() = setupShot("land_31_setup_merge", 1)
    @Test @Config(qualifiers = "w800dp-h1280dp-port-night-xhdpi") fun tablet_30_setup_merge() = setupShot("tablet_30_setup_merge", 1)
    /** 3.0.55: scrolled part of the way: what goes under the title and the button fades, and is not cut along a line. */
    private val setupScrolled: () -> Unit = {
        rule.onRoot().performTouchInput { swipe(Offset(centerX * 0.6f, centerY + height * 0.18f), Offset(centerX * 0.6f, centerY - height * 0.02f), 900) }
        rule.mainClock.advanceTimeBy(2_000)
    }
    @Test @Config(qualifiers = "w360dp-h640dp-port-notnight-xxhdpi") fun phone_87_setup_scrolled() =
        setupShot("phone_87_setup_scrolled", 0, light = true, before = setupScrolled)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_32_setup_scrolled() =
        setupShot("land_32_setup_scrolled", 0, before = setupScrolled)

    /** The settings list with the guided setup's row at the head of «المعالجة». */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_88_settings_setup_row() = shot("phone_88_settings_setup_row", Tab.SETTINGS)

    // ------------------------------------------------------------------ 3.0.46: the «محلي» engine (local models)

    private val nuqtaModel = com.abdulrahman.hardsubocr.core.LocalModel(
        id = com.abdulrahman.hardsubocr.core.LocalPresets.NUQTA_08B.id, name = com.abdulrahman.hardsubocr.core.LocalPresets.NUQTA_08B.name,
        modelFile = "nuqta-ocr-0.8b-Q4_K_M.gguf", mmprojFile = "nuqta-ocr-0.8b-mmproj-f16.gguf",
        modelBytes = 559_595_520L, mmprojBytes = 204_986_688L, arch = "qwen35", quant = "Q4_K_M",
        sha256 = com.abdulrahman.hardsubocr.core.LocalPresets.NUQTA_08B.model.sha256, preset = com.abdulrahman.hardsubocr.core.LocalPresets.NUQTA_08B.id, thinks = true
    )
    private val paddleModel = com.abdulrahman.hardsubocr.core.LocalModel(
        id = com.abdulrahman.hardsubocr.core.LocalPresets.PADDLE_18.id, name = com.abdulrahman.hardsubocr.core.LocalPresets.PADDLE_18.name,
        modelFile = "PaddleOCR-VL-1.8-GGUF.gguf", mmprojFile = "PaddleOCR-VL-1.8-GGUF-mmproj.gguf",
        modelBytes = 935_768_736L, mmprojBytes = 881_770_560L, arch = "paddleocr", quant = "Q8_0",
        sha256 = com.abdulrahman.hardsubocr.core.LocalPresets.PADDLE_18.model.sha256, preset = com.abdulrahman.hardsubocr.core.LocalPresets.PADDLE_18.id
    )
    private val otherModel = com.abdulrahman.hardsubocr.core.LocalModel(
        id = "m-3f9a0c11d2e4", name = "Qwen3-VL-2B-Instruct-Q4_K_M", modelFile = "Qwen3-VL-2B-Instruct-Q4_K_M.gguf", mmprojFile = "mmproj-F16.gguf",
        modelBytes = 1_107_000_000L, mmprojBytes = 819_000_000L, arch = "qwen3vl", quant = "Q4_K_M", sha256 = "3f9a0c11d2e4aa"
    )

    /** The local engine chosen, on a phone that runs models, with [state] set on its panel; the engine card open. */
    private fun localShot(
        name: String, state: (LocalModelsUi) -> Unit, scrollTo: String? = null, look: Pair<com.abdulrahman.hardsubocr.ui.theme.ThemeMode, com.abdulrahman.hardsubocr.ui.theme.Design>? = null,
        openCard: Boolean = true, scrollToPart: Boolean = false, check: (() -> Unit)? = null
    ) {
        com.abdulrahman.hardsubocr.core.LlmNative.previewAvailable = true
        try {
            shot(name, Tab.EXTRACT, look = look, setup = { vm ->
                vm.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.LOCAL)
                state(vm.local)
            }) {
                // the engine card opens by itself while the engine is not ready (no model yet): only a closed one is tapped
                if (openCard && rule.onAllNodesWithText("مكان التشغيل").fetchSemanticsNodes().isEmpty()) {
                    rule.onNodeWithText("محرك القراءة").performClick()
                    rule.mainClock.advanceTimeBy(1_500)
                }
                scrollTo?.let { rule.onAllNodesWithText(it, substring = scrollToPart).onFirst().performScrollTo(); rule.mainClock.advanceTimeBy(800) }
                check?.invoke()
            }
        } finally {
            com.abdulrahman.hardsubocr.core.LlmNative.previewAvailable = null
        }
    }

    /** No model yet: the next-step card asks for one (no key: a local model needs none). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_90_local_next_step() =
        localShot("phone_90_local_next_step", { it.preview() }, openCard = false) {
            rule.onNodeWithText("أضِف نموذجًا محليًا").assertExists()
        }

    /** The five engines: «محلي» across the last row. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_91_local_tiles() =
        localShot("phone_91_local_tiles", { it.preview() }, scrollTo = "مكان التشغيل")

    /** No model yet: the known model to download, and the two ways to add one. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_92_local_add() =
        localShot("phone_92_local_add", { it.preview() }, scrollTo = "من الجوال") {
            rule.onNodeWithText("تنزيل (765 م.ب)").assertExists()
        }

    /** A download under way (3.0.49: the app's own, its speed and connections, pause and cancel). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_93_local_download() =
        localShot("phone_93_local_download", {
            val p = com.abdulrahman.hardsubocr.core.LocalPresets.NUQTA_08B
            it.preview(download = com.abdulrahman.hardsubocr.data.LocalModelStore.Download(p.id, p.name, p.id, listOf(p.model.name, p.mmproj.name), listOf(p.model.url, p.mmproj.url), emptyList(), listOf(p.model.sha256, p.mmproj.sha256)),
                done = 318_000_000L, total = p.totalBytes, speed = 54.3, connections = 12)
        }, scrollTo = "إيقاف مؤقت") {
            rule.onNodeWithText("إيقاف مؤقت").assertExists()
        }

    /** 3.0.49: the same download paused: «متابعة» continues from its complete pieces. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_93b_local_download_paused() =
        localShot("phone_93b_local_download_paused", {
            val p = com.abdulrahman.hardsubocr.core.LocalPresets.NUQTA_08B
            it.preview(download = com.abdulrahman.hardsubocr.data.LocalModelStore.Download(p.id, p.name, p.id, listOf(p.model.name, p.mmproj.name), listOf(p.model.url, p.mmproj.url), emptyList(), listOf(p.model.sha256, p.mmproj.sha256)),
                done = 318_000_000L, total = p.totalBytes, paused = true)
        }, scrollTo = "متابعة") {
            rule.onNodeWithText("متابعة").assertExists()
        }

    /** 3.0.49: a model from a Hugging Face repository: its model files (Q4_0 chosen) and the F16 vision file. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_93c_local_hf_dialog() =
        localShot("phone_93c_local_hf_dialog", {
            val e = { path: String, size: Long -> com.abdulrahman.hardsubocr.core.HfRepo.Entry(path, size, "00") }
            it.preview(hf = com.abdulrahman.hardsubocr.core.HfRepo.listing("unsloth/Qwen3-VL-8B-Instruct-GGUF", "main", listOf(
                e("Qwen3-VL-8B-Instruct-Q2_K.gguf", 3281734496), e("Qwen3-VL-8B-Instruct-Q4_0.gguf", 4787333984),
                e("Qwen3-VL-8B-Instruct-Q4_K_M.gguf", 5027785568), e("Qwen3-VL-8B-Instruct-Q8_0.gguf", 8709520224),
                e("mmproj-F16.gguf", 1159030336), e("mmproj-BF16.gguf", 1162569280))))
        }, scrollTo = "Hugging Face") {
            rule.onNodeWithText("Hugging Face").performClick()
            rule.mainClock.advanceTimeBy(1_200)
            rule.waitForIdle()
            rule.onNodeWithText("ملف النموذج").assertExists()
            windowsShot("phone_93d_local_hf_dialog_window")
        }

    /**
     * 3.0.49: every window on the screen, the dialogs above the app (a Compose Dialog is a window of its own, which
     * the activity's capture leaves out): each window's view drawn where the window manager placed it.
     */
    private fun windowsShot(name: String) {
        val wmg = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val views = (wmg.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(wmg) as List<android.view.View>).toList()
        val main = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(main.width, main.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        for (v in views) {
            if (v.width == 0 || v.height == 0) continue
            val at = IntArray(2).also { v.getLocationOnScreen(it) }
            c.save()
            c.translate(at[0].toFloat(), at[1].toFloat())
            if (v !== main) c.drawColor(0x5C000000)   // the dim behind a dialog
            v.draw(c)
            c.restore()
        }
        val dir = File("build/shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Two models in, Nuqta chosen: its picture size and instructions. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_94_local_model() =
        localShot("phone_94_local_model", { it.preview(listOf(nuqtaModel, otherModel), nuqtaModel.id) }, scrollTo = "حجم الصورة للنموذج")

    /** Further down: the instructions, the cross-check and the model test's result (its text as the CI emulator gave it). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_95_local_test() =
        localShot("phone_95_local_test", {
            it.preview(listOf(nuqtaModel, otherModel), nuqtaModel.id, test = LocalModelsUi.Test(true, "✓ قرأ «مرحبا بكم»: الحروف صحيحة، والتشكيل يختلف عن «مرحبًا بكم» — قراءة الصورة 49.7 ث (وتحميل النموذج 2.4 ث، مرة واحدة في كل مهمة)"))
        }, scrollTo = "▶ تجربة النموذج")

    /** On a server: its address, the model's name there and what kind of model it is. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_96_local_server() =
        localShot("phone_96_local_server", { it.preview(runtime = com.abdulrahman.hardsubocr.core.LocalRuntime.SERVER) }, scrollTo = "نوع النموذج")

    @Test @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi") fun phone_97_local_model_light() =
        localShot("phone_97_local_model_light", { it.preview(listOf(nuqtaModel), nuqtaModel.id) }, scrollTo = "حجم الصورة للنموذج",
            look = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.LIGHT to com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE)

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun land_32_local_model() =
        localShot("land_32_local_model", { it.preview(listOf(nuqtaModel, otherModel), nuqtaModel.id) }, scrollTo = "حجم الصورة للنموذج")

    /** 3.0.47: where the model computes, after the NPU or GPU ended the model's process once («تلقائي» on the CPU). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_99_local_device() =
        localShot("phone_99_local_device", {
            it.preview(listOf(nuqtaModel, paddleModel), paddleModel.id, accelFailed = true)
        }, scrollTo = "حذف النموذج من الجوال") {
            rule.onNodeWithText("العصبي").assertExists()
        }

    /** 3.0.48: the model test on the phone: the warm reading timed stage by stage, and the copyable technical report. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_99c_local_test_report() =
        localShot("phone_99c_local_test_report", {
            it.preview(
                listOf(nuqtaModel), nuqtaModel.id, accel = com.abdulrahman.hardsubocr.core.LocalAccel.GPU,
                test = LocalModelsUi.Test(
                    true,
                    "✓ قرأ «مرحبًا بكم» كما كُتبت\nزمن القراءة 0.9 ث على المعالج الرسومي\nترميز الصورة 0.5 ث · قراءة رموزها 0.2 ث · الكتابة 0.2 ث (6 رمز)\nأول قراءة مع تحميل النموذج وتهيئته 6.3 ث، وتحدث مرة واحدة في كل مهمة",
                    "HardSub OCR 3.0.48 · nubia NX809J · Android 17\nmodel: Nuqta OCR · accelerator: gpu · device: GPUOpenCL · threads: 8\n— llama.cpp —\nggml_opencl: perf hint high (cl_qcom_perf_hint)\nload_tensors: offloaded 25/25 layers to GPU"
                )
            )
        }, scrollTo = "▼ عرض التفاصيل التقنية") {
            rule.onNodeWithText("▼ عرض التفاصيل التقنية").assertExists()
        }

    /** 3.0.47: the model's process ended during the test (the words the app gives, from Android's record). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_99b_local_process_ended() =
        localShot("phone_99b_local_process_ended", {
            it.preview(listOf(nuqtaModel, paddleModel), paddleModel.id, accelFailed = true,
                test = LocalModelsUi.Test(false, "✖ توقفت عملية النموذج المحلي أثناء قراءة الصورة: أغلقها النظام لأن الذاكرة لم تكفِ (ذاكرة الجوال 16.0 غ.ب). جرّب نموذجًا أصغر أو حجم صورة أصغر.\nالتطبيق نفسه لم يتوقف."))
        }, scrollTo = "التطبيق نفسه لم يتوقف", scrollToPart = true)

    /** A phone without 64-bit ARM: the panel says so and reads through a server. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-night-xxhdpi") fun phone_98_local_no_arm64() {
        com.abdulrahman.hardsubocr.core.LlmNative.previewAvailable = false
        shot("phone_98_local_no_arm64", Tab.EXTRACT, setup = { vm ->
            vm.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.LOCAL)
            vm.local.preview(runtime = com.abdulrahman.hardsubocr.core.LocalRuntime.SERVER)
        }) {
            if (rule.onAllNodesWithText("مكان التشغيل").fetchSemanticsNodes().isEmpty()) {
                rule.onNodeWithText("محرك القراءة").performClick()
                rule.mainClock.advanceTimeBy(1_500)
            }
            rule.onAllNodesWithText("مكان التشغيل").onFirst().performScrollTo()
            rule.mainClock.advanceTimeBy(800)
        }
        com.abdulrahman.hardsubocr.core.LlmNative.previewAvailable = null
    }
}
