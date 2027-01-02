package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.ui.EditorPic
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.PictureLoader
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.ThemeMode
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 3.0.57: the editor's glass that grows out of its button, and the lines that go through the open one, on a real Android
 * (.github/workflows/frames.yml, "[panel]"): what each of their frames costs, and, slowed ten times, a picture of every part of
 * the way from the first frame to the last, for a person to look at. Nothing is asserted.
 */
@RunWith(AndroidJUnit4::class)
class PanelOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private val act: ComponentActivity get() {
        var a: ComponentActivity? = null
        repeat(30) {
            inst.runOnMainSync { a = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() as? ComponentActivity }
            if (a != null) return a!!
            Thread.sleep(500)
        }
        throw AssertionError("no activity")
    }

    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun <T> node(of: (SemanticsNode) -> Boolean, take: (SemanticsNode) -> T): T? {
        val a = act
        var r: T? = null
        inst.runOnMainSync { r = root(a.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull(of)?.let(take) }
        return r
    }
    private fun says(n: SemanticsNode, t: String) = n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith(t) } == true
    private fun place(t: String): Rect? = node({ says(it, t) }) { it.boundsInWindow }
    private fun press(t: String): Boolean {
        val a = node({ says(it, t) && it.config.getOrNull(SemanticsActions.OnClick) != null }) { it.config.getOrNull(SemanticsActions.OnClick)?.action }
        if (a == null) { say("not there: $t"); return false }
        inst.runOnMainSync { a() }
        return true
    }
    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }
    /** A finger's touch on what says [t]. */
    private fun tap(t: String, held: Long = 60): Boolean {
        val c = place(t)?.center ?: return false.also { say("not on the screen: $t") }
        val at = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, at, c.x, c.y); Thread.sleep(held); send(MotionEvent.ACTION_UP, at, c.x, c.y)
        Log.i("HSTOUCH", "$t at ${c.x.toInt()},${c.y.toInt()} for ${SystemClock.uptimeMillis() - at} ms")
        return true
    }
    /** The tools' glass is open and still, or back on its button: the emulator draws a few frames a second, and a hand of its own would be ahead of them. */
    private fun tools(open: Boolean) {
        wait(20_000) { (place("فتح ترجمة") != null || place("تقديم") != null) == open }
        var last: Rect? = null
        wait(15_000) { val now = place("فتح ترجمة") ?: place("تقديم"); val still = now == last; last = now; Thread.sleep(350); still }
        Thread.sleep(if (open) 500 else 2_500)
    }
    /** A page has come over the open panel and stands there, or has gone from it. */
    private fun page(over: Boolean) {
        if (!wait(20_000) { (place("فتح ترجمة") == null) == over }) say("a page over the panel: not $over")
        Thread.sleep(if (over) 2_500 else 900)
    }
    /** What there is now, for the reader of a run: whether lines are being picked, and which of the panel's pages is there. */
    private fun now(step: String) {
        val m = vm.editor.marking
        if (step.contains("opening") && place("فتح ترجمة") == null) { say("  the tools are not there after $step; the app has the window: ${act.hasWindowFocus()}"); shot("lost_${step.filter { it.isLetterOrDigit() }}") }
        if (m || step.startsWith("!")) say("  after $step: picking ${m}, ${vm.editor.marked.size} picked, open line ${vm.editor.selected}, menu ${place("فتح ترجمة")}, shift ${place("تقديم")}, back ${place("رجوع")}, dots ${place("الأدوات")}")
    }
    /** (With the time it is: a key without one is ten seconds late for Android, which lets it fall without a word.) */
    private fun back() {
        val at = SystemClock.uptimeMillis()
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val e = KeyEvent(at, SystemClock.uptimeMillis(), a, KeyEvent.KEYCODE_BACK, 0, 0, -1, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD)
            if (!auto.injectInputEvent(e, true)) say("the way back was not taken")
        }
    }
    private fun file(name: String) = File(inst.targetContext.filesDir, "player_panel_$name")
    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> file("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun speed(of: Int) { auto.executeShellCommand("settings put global animator_duration_scale $of").close(); Thread.sleep(1_200) }

    /** [run] slowed [slow] times, photographed as fast as the emulator lets it: [frames] pictures, side by side at [part] of their size. */
    private fun strip(name: String, frames: Int, part: Float, columns: Int, slow: Int = 10, every: Int = 0, run: () -> Unit) {
        speed(slow)
        val shots = ArrayList<Pair<Long, Bitmap>>()
        val t0 = SystemClock.uptimeMillis()
        run()
        var none = 0
        while (shots.size < frames) {
            val t = SystemClock.uptimeMillis() - t0
            // (an emulator that is behind gives none now and then)
            val b = auto.takeScreenshot() ?: if (++none > 40) break else { Thread.sleep(250); continue }
            shots += t to Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), (b.width * part).toInt(), (b.height * part).toInt(), true)
            b.recycle()
            // ([every]: ms from one to the next, of the movement as it is at its own speed)
            val rest = maxOf(90, every * slow) - (SystemClock.uptimeMillis() - t0 - t)
            if (rest > 0) Thread.sleep(rest)
        }
        speed(1)
        Thread.sleep(1_500)
        if (shots.isEmpty()) return
        val w = shots[0].second.width; val h = shots[0].second.height
        val rows = (shots.size + columns - 1) / columns
        val out = Bitmap.createBitmap(columns * (w + 8), rows * (h + 40), Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; color = Color.BLACK }
        shots.forEachIndexed { k, (t, b) -> val x = (k % columns) * (w + 8f); val y = (k / columns) * (h + 40f); c.drawText("${t / slow} ms", x + 6, y + 28, p); c.drawBitmap(b, x, y + 36, null) }
        file("$name.jpg").outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        say("strip $name: ${shots.size} pictures of ${shots.last().first / slow} ms")
    }

    /** What the system's threads and the drawing do while [run] goes on, for the reader (tools/frames.sh brings it, atrace's own text). */
    private fun traced(name: String, ms: Long, run: () -> Unit) {
        fun shell(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(c))
        shell("atrace --async_start -b 40000 gfx view").use { it.readBytes() }
        run(); Thread.sleep(ms)
        file("$name.trace.gz").outputStream().let { java.util.zip.GZIPOutputStream(it) }.use { out -> shell("atrace --async_stop").use { it.copyTo(out) } }
    }

    private val frames = ConcurrentLinkedQueue<LongArray>()
    private val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
        frames += longArrayOf(
            m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) + m.getMetric(FrameMetrics.ANIMATION_DURATION), m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION), m.getMetric(FrameMetrics.DRAW_DURATION),
            m.getMetric(FrameMetrics.SYNC_DURATION) + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION), m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
        )
    }
    /** [turns] times [run]: what the frames cost the app's thread. */
    private fun measured(name: String, turns: Int, settle: Long, run: (Int) -> Unit) {
        frames.clear()
        repeat(turns) { k -> run(k); Thread.sleep(settle) }
        val l = frames.toList()
        if (l.isEmpty()) { say("$name: no frames"); return }
        fun ms(of: (LongArray) -> Long, q: Double) = l.map(of).sorted().let { it[((it.size - 1) * q).toInt()] / 1e6 }
        val own: (LongArray) -> Long = { it[0] + it[1] + it[2] }
        say(String.format(Locale.US, "%-34s %4d frames, %4.1f a turn | the app's thread: half %4.1f ms, nine of ten %4.1f, longest %5.1f | recomposing %4.1f/%5.1f, laying out %4.1f/%5.1f, recording %4.1f/%5.1f | over 8.3 ms %3d, over 16.7 %3d",
            name, l.size, l.size / turns.toDouble(), ms(own, 0.5), ms(own, 0.9), ms(own, 1.0), ms({ it[0] }, 0.5), ms({ it[0] }, 1.0), ms({ it[1] }, 0.5), ms({ it[1] }, 1.0), ms({ it[2] }, 0.5), ms({ it[2] }, 1.0),
            l.count { own(it) > 8_333_333 }, l.count { own(it) > 16_666_667 }))
    }

    private val words = listOf("لم أنظر إلى أحد غيرك قط", "أعرف ذلك", "كنا نظن أن الشتاء لن ينتهي\nلكن الربيع جاء في موعده", "هل رأيت إلى أين ذهب؟", "سأعود قبل أن تغيب الشمس", "شكرًا لك… لن أنسى هذا أبدًا", "انتبه! الحافة قريبة جدًا")
    private val talk = List(620) { k -> val at = 600L + k * 2_620L; SubEntry(at, at + 1_300 + (k % 4) * 260, words[k % words.size]) }
    /** A picture of a line as an extraction leaves it: the subtitle's place, its words outlined. */
    private fun strips(): List<EditorPic> = talk.take(60).mapIndexed { k, e ->
        val b = Bitmap.createBitmap(1254, 200 + (k % 3) * 14, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 1254f, 200f, Color.HSVToColor(floatArrayOf(k * 47f % 360, 0.35f, 0.42f)), Color.HSVToColor(floatArrayOf((k * 47f + 70) % 360, 0.4f, 0.66f)), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1254f, b.height.toFloat(), p); p.shader = null
        p.textAlign = Paint.Align.CENTER; p.textSize = 54f
        val l = e.text.split("\n")
        l.forEachIndexed { n, t ->
            val y = b.height * (if (l.size == 1) 0.62f else 0.42f + 0.36f * n)
            p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.color = Color.BLACK; c.drawText(t, 627f, y, p)
            p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawText(t, 627f, y, p)
        }
        val uri = Uri.parse("content://panel/$k")
        PictureLoader.fixed[uri] = b.asImageBitmap()
        EditorPic(e.startMs, e.endMs, uri, "$k")
    }

    private lateinit var vm: MainViewModel
    private fun main(run: () -> Unit) = inst.runOnMainSync(run)
    private fun watch(thread: HandlerThread) { val a = act; main { a.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) } }
    private fun turn(way: Int) { val a = act; main { a.requestedOrientation = way }; Thread.sleep(8_000) }
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (until()) return true; Thread.sleep(60) }; return false }

    private fun editor() {
        Thread.sleep(4_000)
        val a = act
        main {
            vm = ViewModelProvider(a)[MainViewModel::class.java]
            vm.closeSetup(); vm.setBackgroundCardForTest(true)
            vm.editor.previewForTest("الحلقة 12", talk, strips(), null)
        }
        wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
        Thread.sleep(4_000)
    }

    /** The same on a tablet (tools/frames.sh gives the screen its size), on its side and upright: out of the dots, and out of a row of the page's own card. */
    @Test fun on_a_tablet() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        Assume.assumeTrue("a tablet's screen", inst.targetContext.resources.configuration.smallestScreenWidthDp >= 600)
        ActivityScenario.launch(MainActivity::class.java).use {
            editor()
            for (side in listOf(true, false)) {
                turn(if (side) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
                val of = if (side) "side" else "upright"
                main { Appearance.mode = if (side) ThemeMode.DARK else ThemeMode.LIGHT; vm.editor.selected = 4 }; Thread.sleep(5_000)
                shot("tablet_$of")
                strip("tablet_${of}_open", 15, 0.25f, if (side) 3 else 5, slow = 16, every = 42) { tap("الأدوات") }
                Thread.sleep(2_000); shot("tablet_${of}_menu")
                strip("tablet_${of}_shut", 12, 0.25f, if (side) 3 else 4, slow = 16, every = 42) { back() }
                Thread.sleep(2_000)
                strip("tablet_${of}_next", 12, 0.25f, if (side) 3 else 4, slow = 16, every = 42) { tap("السطر التالي") }
                Thread.sleep(2_000)
                // (on the page's own card: the lowest that says it)
                strip("tablet_${of}_row", 12, 0.25f, if (side) 3 else 4, slow = 16, every = 42) { tap("إزاحة التوقيت") }
                Thread.sleep(2_000); shot("tablet_${of}_shift"); back(); Thread.sleep(2_000)
            }
            main { Appearance.mode = ThemeMode.SYSTEM }
            say("✓ photographed as a tablet")
        }
    }

    /** 3.0.58, as he photographed it: the light glass of the menu where a black film lies under it. */
    @Test fun over_a_black_film() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        Assume.assumeTrue("a phone's screen", inst.targetContext.resources.configuration.smallestScreenWidthDp < 600)
        val film = File(inst.targetContext.filesDir, "black.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            editor()
            main { Appearance.mode = ThemeMode.LIGHT; vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.avi"); vm.editor.selected = null }
            wait(60_000) { vm.editor.playheadMs != null }
            Thread.sleep(6_000)
            tap("الأدوات"); tools(true); Thread.sleep(1_500); shot("black_light_menu"); back(); tools(false)
            main { Appearance.mode = ThemeMode.SYSTEM }
            say("✓ over a black film")
        }
    }

    /** Nothing on the screen moves any more: an emulator that draws a frame a second is far behind a finger. */
    private fun rests() {
        fun now() = (0 until 8).firstNotNullOf { k -> if (k > 0) Thread.sleep(400); auto.takeScreenshot() }.copy(Bitmap.Config.ARGB_8888, false)
        // (glass over a whole screen takes it seconds a picture: four of them alike, two seconds and more apart)
        var was = now(); var same = 0
        repeat(40) { Thread.sleep(2_200); val n = now(); if (n.sameAs(was)) { if (++same == 3) return } else same = 0; was = n }
        say("it does not come to rest")
    }

    /** 3.0.62: the list of the fonts back into the row it came out of: as it was opened, after another font was chosen, and with the keyboard over it. */
    @Test fun the_fonts_list_shuts() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        Assume.assumeTrue("a phone's screen", inst.targetContext.resources.configuration.smallestScreenWidthDp < 600)
        /** A touch on [t], once it is there and all is still; and what comes of it, [then], still too. */
        fun go(t: String, then: String) { if (!wait(30_000) { place(t) != null }) say("not there: $t"); rests(); tap(t); if (!wait(30_000) { place(then) != null }) say("after $t not there: $then"); rests() }
        val row = "الخط: "; val search = "البحث في الخطوط"
        val thread = HandlerThread("frames").apply { start() }
        auto.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1").close()
        ActivityScenario.launch(MainActivity::class.java).use {
            editor(); watch(thread)
            main { Appearance.mode = ThemeMode.LIGHT; vm.editor.convertTo(com.abdulrahman.hardsubocr.core.SubFormat.ASSA); vm.editor.selected = null }; vm.fonts.ready(); Thread.sleep(2_500)
            // (a style no line is in: the lines behind the page have the names of theirs)
            main { val s = vm.editor.styles.first(); vm.editor.restyle(listOf(s, s.copy(name = "أغنية"))) }; fun style() = vm.editor.styles.last()
            val own = "\u2068أغنية\u2069"
            go("الأدوات", "الأنماط"); go("الأنماط", own); go(own, row)
            val at = place(row)
            measured("the fonts' list opens and shuts", 6, 300) { k -> if (k % 2 == 0) go(row, search) else { tap("رجوع"); wait(20_000) { place(search) == null }; rests() } }
            strip("fonts_open", 20, 0.30f, 10) { tap(row) }; rests(); shot("fonts")
            strip("fonts_shut", 20, 0.30f, 10) { tap("رجوع") }; rests()
            // another font first
            go(row, search)
            val now = style().font; val other = vm.fonts.phone.filter { !it.name.equals(now, true) }.firstOrNull { place("\u2068${it.name}\u2069") != null }
            if (other == null) say("no other font is seen") else { tap("\u2068${other.name}\u2069"); rests() }
            strip("fonts_shut_chosen", 20, 0.30f, 10) { tap("رجوع") }; rests()
            say("chosen: ${other?.name}, in the style ${style().font}; the row where it was: ${place(row) == at}")
            // while it is written in
            go(row, search); tap(search); rests(); shot("fonts_typing")
            strip("fonts_shut_typing", 24, 0.30f, 12) { tap("رجوع") }; rests(); shot("fonts_after")
            main { Appearance.mode = ThemeMode.SYSTEM }; say("✓ the fonts' list")
        }
        thread.quitSafely()
    }

    @Test fun first_frame_to_last() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        Assume.assumeTrue("a phone's screen", inst.targetContext.resources.configuration.smallestScreenWidthDp < 600)
        val thread = HandlerThread("frames").apply { start() }
        ActivityScenario.launch(MainActivity::class.java).use {
            editor()
            watch(thread)
            // at their own speed
            measured("the tools grow out of the dots", 6, 300) { k -> tap("الأدوات"); tools(true); now("${k}th opening"); back(); tools(false); now("${k}th closing") }
            tap("الأدوات"); tools(true); now("!the opening")
            measured("a small tool and back", 8, 300) { k -> if (k % 2 == 0) tap("إزاحة التوقيت") else tap("رجوع"); tools(true); now("!step $k") }
            // 3.0.58: a page of a tool's own comes over the open panel, which is there when it has gone
            measured("a page over the tools and back", 8, 300) { k -> if (k % 2 == 0) { tap("استبدال متعدد"); page(true) } else { back(); page(false) } }
            now("!the pages"); tools(true)
            back(); tools(false); now("!the end")
            say("lines are being picked by hand: ${vm.editor.marking}")
            measured("a line opens and shuts", 8, 900) { k -> main { vm.editor.selected = if (k % 2 == 0) 2 else null } }
            main { vm.editor.selected = 4 }; Thread.sleep(1_500)
            measured("the next line", 10, 700) { tap("السطر التالي") }
            measured("a held arrow", 1, 300) { tap("السطر التالي", held = 3_000) }
            // what the first dialog has to wait for
            traced("dialog", 5_000) { if (!tap("البداية 0")) tap("النهاية 0") }
            back(); Thread.sleep(1_500)
            traced("dialog_again", 3_000) { if (!tap("البداية 0")) tap("النهاية 0") }
            back(); Thread.sleep(1_500)
            // slowed, and photographed
            main { vm.editor.selected = null }; Thread.sleep(1_500)
            for (light in listOf(false, true)) {
                main { Appearance.mode = if (light) ThemeMode.LIGHT else ThemeMode.DARK }; Thread.sleep(2_500)
                val of = if (light) "light" else "dark"
                // (each of them where it was going before the next: an emulator may be long behind)
                strip("open_$of", 28, 0.30f, 14) { tap("الأدوات") }
                tools(true); shot("menu_$of")
                strip("small_$of", 20, 0.30f, 10) { tap("إزاحة التوقيت") }
                tools(true); shot("shift_$of")
                strip("small_back_$of", 20, 0.30f, 10) { tap("رجوع") }
                tools(true)
                strip("page_over_$of", 16, 0.30f, 8) { tap("مزامنة تلقائية") }
                page(true)
                strip("page_gone_$of", 16, 0.30f, 8) { back() }
                page(false); tools(true)
                strip("shut_$of", 24, 0.30f, 12) { back() }
                tools(false)
                strip("line_opens_$of", 20, 0.30f, 10) { main { vm.editor.selected = 2 } }
                Thread.sleep(1_500); shot("line_$of")
                strip("line_next_$of", 20, 0.30f, 10) { tap("السطر التالي") }
                Thread.sleep(1_500)
                if (tap("البداية 0") || tap("النهاية 0")) { Thread.sleep(2_500); shot("dialog_$of"); back(); Thread.sleep(1_500) }
                strip("line_shuts_$of", 20, 0.30f, 10) { main { vm.editor.selected = null } }
                Thread.sleep(1_500)
            }
            turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
            watch(thread); main { vm.editor.selected = 4 }; Thread.sleep(3_000)
            shot("side_line_light")
            measured("on its side: the tools", 6, 2_500) { if (wait(20_000) { place("الأدوات") != null } && tap("الأدوات")) { tools(true); if (place("فتح ترجمة") != null) back(); tools(false) } }
            measured("on its side: the next line", 10, 700) { tap("السطر التالي") }
            strip("side_open", 24, 0.32f, 6) { tap("الأدوات") }
            Thread.sleep(1_500); shot("side_menu_light"); back(); tools(false)
            strip("side_next", 16, 0.32f, 4) { tap("السطر التالي") }
            // with a film: the speeds
            val film = File(inst.targetContext.filesDir, "talk.mp4")
            if (film.exists()) {
                turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
                main { Appearance.mode = ThemeMode.DARK; vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4"); vm.editor.selected = 6 }
                if (wait(60_000) { vm.editor.playheadMs != null }) {
                    Thread.sleep(5_000); shot("film_dark")
                    // light glass over the film
                    main { Appearance.mode = ThemeMode.LIGHT; vm.editor.selected = null }; Thread.sleep(2_500)
                    tap("الأدوات"); tools(true); shot("film_light_menu"); back(); tools(false)
                    main { Appearance.mode = ThemeMode.DARK; vm.editor.selected = 6 }; Thread.sleep(2_500)
                    strip("speeds_open", 24, 0.30f, 12) { tap("سرعة التشغيل") }
                    Thread.sleep(1_500); shot("speeds_dark")
                    strip("speeds_shut", 18, 0.30f, 9) { back() }
                } else say("the film did not open")
            }
            main { Appearance.mode = ThemeMode.SYSTEM }
            say("✓ photographed")
        }
        thread.quitSafely()
    }
}
