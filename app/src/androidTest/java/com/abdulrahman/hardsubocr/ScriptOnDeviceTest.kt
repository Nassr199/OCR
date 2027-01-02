package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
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
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssDraw
import com.abdulrahman.hardsubocr.core.AssHead
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.Hydra
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.data.FontShelf
import com.abdulrahman.hardsubocr.ui.AssScreen
import com.abdulrahman.hardsubocr.ui.EditorPlayerUi
import com.abdulrahman.hardsubocr.ui.HydraWay
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.ThemeMode
import dev.jdtech.mpv.MPVLib
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer

/**
 * 3.0.59: a script's lines drawn by the libass that lies in the app's own player, on a real Android (.github/workflows/frames.yml,
 * "[ass]"): that they are drawn there as this project's own tests have them drawn, in their colours and the words in their order, and
 * what it takes; then the editor with a script over a film, for a person to look at.
 */
@RunWith(AndroidJUnit4::class)
class ScriptOnDeviceTest {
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
    private fun file(name: String) = File(inst.targetContext.filesDir, "player_panel_$name")
    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> file("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun speed(of: Int) { auto.executeShellCommand("settings put global animator_duration_scale $of").close(); Thread.sleep(1_200) }

    /** [run] slowed [slow] times, photographed as fast as the emulator lets it: [frames] pictures, side by side at [part] of their size. */
    private fun strip(name: String, frames: Int, part: Float, columns: Int, slow: Int = 10, every: Int = 0, only: ((Bitmap) -> android.graphics.Rect)? = null, run: () -> Unit) {
        speed(slow)
        val shots = ArrayList<Pair<Long, Bitmap>>()
        val t0 = SystemClock.uptimeMillis()
        run()
        while (shots.size < frames) {
            val t = SystemClock.uptimeMillis() - t0
            val b = auto.takeScreenshot() ?: break
            val r = only?.invoke(b) ?: android.graphics.Rect(0, 0, b.width, b.height)
            shots += t to Bitmap.createScaledBitmap(Bitmap.createBitmap(b.copy(Bitmap.Config.ARGB_8888, false), r.left, r.top, r.width(), r.height()), (r.width() * part).toInt(), (r.height() * part).toInt(), true)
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

    private lateinit var vm: MainViewModel
    private fun main(run: () -> Unit) = inst.runOnMainSync(run)
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (until()) return true; Thread.sleep(60) }; return false }
    private fun asked() = Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")

    // ---------------------------------------------------------------- libass itself

    private fun script(vararg lines: String, style: AssStyle = AssStyle(font = "Roboto", size = 90.0, outlineWidth = 0.0, shadowDepth = 0.0)) =
        AssHead.fresh("x", 1920, 1080, style).toString() + "\n" + lines.joinToString("\n") { "Dialogue: 0,0:00:01.00,0:00:05.00,Default,,0,0,0,,$it" } + "\n"
    private fun AssDraw.shown(ms: Long): Bitmap { frame(0); frame(ms); val b = ByteBuffer.allocateDirect(room); assertTrue(take(b)); b.position(0); b.limit(room); return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(b) } }
    private fun Bitmap.count(of: (Int) -> Boolean): Int { val p = IntArray(width * height); getPixels(p, 0, width, 0, 0, width, height); return p.count(of) }

    @Test fun drawn_as_players_draw_it() {
        asked()
        assertTrue("the player's library has libass", AssDraw.usable)
        val t0 = SystemClock.elapsedRealtimeNanos()
        AssDraw.open(FontShelf.INSTEAD)!!.use { d ->
            say("libass opened in ${(SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000} ms")
            d.size(1920, 1080, 1920, 1080)
            // red is red, and blue is blue
            d.script(script("{\\c&H0000FF&}Red"))
            val red = d.shown(2_000)
            assertTrue(red.count { Color.alpha(it) > 200 && Color.red(it) > 200 && Color.blue(it) < 40 } > 200); assertEquals(0, red.count { Color.alpha(it) > 200 && Color.blue(it) > 200 })
            say("fonts taken: ${d.fonts().joinToString { it.first + " → " + it.second }}")
            // an Arabic line with a coloured word in the middle: read by its own letters, the last word is on the left
            for (auto in listOf(true, false)) {
                d.script(script("${if (auto) "{\\fe-1}" else ""}قال {\\c&H0000FF&}أحمد{\\c&HFF0000&} نعم"))
                val b = d.shown(2_000)
                fun middle(of: (Int) -> Boolean): Double { var n = 0; var s = 0.0; for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) if (of(b.getPixel(x, y))) { n++; s += x }; return if (n == 0) -1.0 else s / n }
                val first = middle { Color.alpha(it) > 200 && Color.red(it) > 200 && Color.blue(it) > 200 }; val word = middle { Color.alpha(it) > 200 && Color.red(it) > 200 && Color.blue(it) < 60 }; val last = middle { Color.alpha(it) > 200 && Color.blue(it) > 200 && Color.red(it) < 60 }
                say("the words of an Arabic line${if (auto) ", read by its letters" else ""}: first at ${first.toInt()}, then ${word.toInt()}, last at ${last.toInt()} of ${b.width}")
                if (auto) assertTrue(last < word && word < first)
                file("words_$auto.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            // what a frame takes: a line that moves and turns, a blurred one, a line that is there already
            for ((name, line) in listOf("still" to "سطر من الترجمة كما هو", "moves" to "{\\move(200,900,1700,200)\\t(\\frz360)}سطر يتحرك ويدور", "blurred" to "{\\blur6\\bord8\\t(\\fs160)}سطر مموّه", "sung" to "{\\fe-1\\kf80}سطر {\\kf80}يُغنّى {\\kf80}كلمة {\\kf80}كلمة")) {
                d.script(script(line, style = AssStyle(font = "Roboto", size = 90.0, outlineWidth = 4.0, shadowDepth = 3.0)))
                val took = ArrayList<Double>()
                for (k in 0 until 90) { val a = SystemClock.elapsedRealtimeNanos(); if (d.frame(1_000L + k * 42) == AssDraw.OTHER) { val b = ByteBuffer.allocateDirect(d.room); d.take(b) }; took += (SystemClock.elapsedRealtimeNanos() - a) / 1e6 }
                took.sort(); say("%-8s a frame at 1080p: half %5.1f ms, nine of ten %5.1f, longest %6.1f".format(java.util.Locale.US, name, took[45], took[81], took[89]))
            }
        }
    }

    /** Set anew as often as a finger moves, the lines are drawn as they go: in a short script, and in one of thousands of lines. */
    @Test fun goes_along_with_a_finger() {
        asked()
        val ctx = inst.targetContext
        val fonts = FontShelf(ctx).apply { ready() }
        val head = AssHead.fresh("x", 1920, 1080, AssStyle(font = "Roboto", size = 78.0)).toString()
        for (n in listOf(400, 12_000)) {
            val all = List(n) { k -> SubEntry(k * 2_000L, k * 2_000L + 1_900, "سطر من الترجمة رقمه $k") }
            lateinit var s: AssScreen
            main { s = AssScreen(ctx, fonts); s.film(1920, 1080); s.sized(1080, 608) }
            var pictures = 0; var last: AssScreen.Shot? = null; var none = 0L; var longest = 0L; var at = SystemClock.uptimeMillis()
            fun look() { val now = SystemClock.uptimeMillis(); if (s.shot !== last) { last = s.shot; pictures++; longest = maxOf(longest, now - at); at = now } else none++ }
            for (k in 0 until 180) {
                main {
                    s.script(null) { part -> com.abdulrahman.hardsubocr.core.SubFormats.toText(com.abdulrahman.hardsubocr.core.SubDoc(SubFormat.ASSA, head, null, all.filter { it.startMs <= part.last && it.endMs >= part.first }.map { if (it.startMs == 60_000L) it.copy(text = "{\\pos(${600 + k * 4},${900 - k * 4})}" + it.text) else it }), "") }
                    s.seen(60_500L); look()
                }
                Thread.sleep(8)
            }
            Thread.sleep(400); main { look() }
            say("$n lines, set anew 180 times, 8 ms apart: $pictures pictures of them, at most $longest ms from one to the next")
            assertTrue("$pictures", pictures > 40)
            main { s.close() }
        }
    }

    // ---------------------------------------------------------------- the editor

    private val words = listOf("لم أنظر إلى أحد غيرك قط", "أعرف ذلك", "كنا نظن أن الشتاء لن ينتهي\nلكن الربيع جاء في موعده", "هل رأيت إلى أين ذهب؟", "سأعود قبل أن تغيب الشمس", "شكرًا لك… لن أنسى هذا أبدًا", "انتبه! الحافة قريبة جدًا")
    private val talk = List(200) { k -> val at = 600L + k * 2_620L; SubEntry(at, at + 1_900, words[k % words.size]) }
    private fun line(k: Int, text: String) { main { vm.editor.setText(k, text) }; Thread.sleep(1_200) }
    /** What says [t] is there and stands still: the emulator draws a few frames a second, and a hand of its own would be ahead of them. */
    private fun still(t: String, within: Long = 25_000): Boolean {
        var last: Rect? = null; var since = 0L
        val there = wait(within) { val now = place(t); val at = SystemClock.uptimeMillis(); if (now == null || now != last) { last = now; since = at }; Thread.sleep(120); now != null && at - since > 1_100 }
        if (!there) say("not standing still: $t")
        return there
    }
    private fun page(k: Int, page: String, name: String, inside: String = "رجوع", close: Boolean = true, then: () -> Unit = {}) {
        main { vm.editor.selected = k }; still("الوسوم")
        tap("الوسوم"); still("إزالة الوسوم")
        if (page.isNotEmpty()) { still(page); tap(page); still(inside) }
        Thread.sleep(1_200); shot("script_$name"); then()
        if (close) { main { vm.tags.shut() }; Thread.sleep(3_500) }
    }

    /**
     * The colours' tool again and again, dark and light, a colour and white: an emulator's own program came to its end more than once as
     * the released app showed it (tools/walk.sh). Each step is told as it begins, so that the last one told is the one it ended in.
     * (By itself: «[ass] [colours]».)
     */
    @Test fun colours() {
        asked()
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("alone") == "1")
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4_000)
            val a = act
            main { vm = ViewModelProvider(a)[MainViewModel::class.java]; vm.closeSetup(); vm.setBackgroundCardForTest(true); vm.editor.previewForTest("الحلقة 12", talk, emptyList(), null); vm.editor.convertTo(SubFormat.ASSA) }
            wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
            fun step(name: String, light: Boolean, text: String, part: String = "الألوان") {
                inst.sendStatus(0, android.os.Bundle().apply { putString("stream", "\n$name") }); say(name)
                main { Appearance.mode = if (light) ThemeMode.LIGHT else ThemeMode.DARK; vm.editor.setText(3, text) }; Thread.sleep(3_000)
                main { vm.editor.selected = 3 }; still("الوسوم"); tap("الوسوم"); still("إزالة الوسوم")
                tap(part); still("رجوع"); Thread.sleep(6_000)
                main { vm.tags.shut() }; Thread.sleep(5_000)
            }
            val white = "هل رأيت إلى أين ذهب؟"; val amber = "هل رأيت {\\c&H4DC9FF&}إلى أين{\\c} ذهب؟"
            for (n in 0..1) {
                if (n == 1) { main { vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4") }; wait(60_000) { vm.editor.playheadMs != null } }
                val on = if (n == 0) "no film" else "a film"
                step("$on, dark, a colour", false, amber); step("$on, dark, white", false, white); step("$on, light, a colour", true, amber); step("$on, light, white", true, white)
                step("$on, light, the edges", true, white, "الحد والظل"); step("$on, light, white again", true, white)
            }
            main { Appearance.mode = ThemeMode.SYSTEM }
            say("✓ the colours, twelve times")
        }
    }

    @Test fun looks() {
        asked()
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4_000)
            val a = act
            main {
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup(); vm.setBackgroundCardForTest(true)
                Appearance.mode = ThemeMode.DARK
                vm.editor.previewForTest("الحلقة 12", talk, emptyList(), null)
                vm.editor.convertTo(SubFormat.ASSA)
                val own = vm.editor.styles.first()
                vm.editor.restyle(listOf(own, own.copy(name = "أغنية", italic = true, primary = AssColor.of(0xC9, 0xF0, 0xFF), outline = AssColor.of(0x16, 0x4A, 0x7A), outlineWidth = 4.0), own.copy(name = "لافتة", size = own.size * 0.8, primary = AssColor.of(0x23, 0x2A, 0x33), outline = AssColor.of(0xF4, 0xF1, 0xE6), outlineWidth = 5.0)))
                vm.editor.assign(talk.indices.filter { it % 9 == 4 }, "أغنية")
                vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4")
            }
            wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
            assertTrue("the film opened", wait(60_000) { vm.editor.playheadMs != null })
            Thread.sleep(5_000); shot("script_list")
            // the fonts of the phone
            val f0 = SystemClock.elapsedRealtime(); vm.fonts.ready(); say("the phone's fonts: ${vm.fonts.phone.size} families, ${vm.fonts.phone.count { it.arabic }} with Arabic letters, looked through in ${SystemClock.elapsedRealtime() - f0} ms")
            line(3, "{\\fad(200,300)\\fe-1}هل رأيت {\\i1\\c&H4DC9FF&}إلى أين{\\i0\\c} ذهب؟")
            main { vm.editor.selected = 3 }; still("الوسوم"); Thread.sleep(4_000); main { vm.editorHandForTest?.goTo(9_300_000) }; Thread.sleep(4_000); shot("script_line")
            page(3, "", "tags"); page(3, "الألوان", "colors")
            page(3, "الموضع", "place", close = false) {
                // the line taken by a finger, and by two
                val r = EditorPlayerUi.placeForTest ?: return@page
                val at = SystemClock.uptimeMillis(); val x = r.center.x; val y = r.bottom - r.height * 0.09f
                send(MotionEvent.ACTION_DOWN, at, x, y); for (k in 1..24) { Thread.sleep(30); send(MotionEvent.ACTION_MOVE, at, x + k * 2f, y - k * r.height * 0.02f) }
                Thread.sleep(4_000); shot("script_place_held"); send(MotionEvent.ACTION_UP, at, x + 48f, y - 24 * r.height * 0.02f); Thread.sleep(1_500)
                say("moved by a finger: ${vm.editor.cues[3].e.text}")
            }
            main { vm.tags.shut() }; Thread.sleep(1_500)
            line(3, "{\\t(200,1500,\\fs130\\c&H4DC9FF&)}هل رأيت إلى أين ذهب؟"); page(3, "التحوّل", "change")
            line(3, "{\\fe-1\\k40}هل {\\k50}رأيت {\\k30}إلى {\\k30}أين {\\k40}ذهب؟")
            page(3, "كاريوكي", "karaoke") {
                press("معاينة السطر")
                val came = wait(20_000) { (vm.editor.playheadMs ?: 0) in 9_300..10_300 }; shot("script_karaoke_plays"); say("the line plays: $came, at ${vm.editor.playheadMs} ms"); Thread.sleep(6_000)
            }
            main { Appearance.mode = ThemeMode.LIGHT }; Thread.sleep(3_500)
            line(3, "{\\pos(960,400)\\frz-18}هل رأيت إلى أين ذهب؟"); page(3, "الدوران", "turn")
            // the styles
            main { vm.editor.selected = null }; Thread.sleep(1_500)
            tap("الأدوات"); still("الأنماط"); shot("script_menu"); tap("الأنماط"); still("\u2068أغنية\u2069"); Thread.sleep(2_500); shot("script_styles")
            tap("\u2068أغنية\u2069"); still("الألوان"); Thread.sleep(2_000); shot("script_style"); press("الألوان"); Thread.sleep(4_500); shot("script_style_colors")
            say("✓ looked at")
        }
    }

    /** Nothing on the screen moves any more: a glass that grows takes this emulator a frame a second and more. */
    private fun rests() {
        fun now() = (0 until 8).firstNotNullOf { k -> if (k > 0) Thread.sleep(400); auto.takeScreenshot() }.copy(Bitmap.Config.ARGB_8888, false)
        var was = now(); var same = 0
        repeat(30) { Thread.sleep(2_000); val n = now(); if (n.sameAs(was)) { if (++same == 2) return } else same = 0; was = n }
        say("it does not come to rest")
    }
    /** The film as it is on the screen, its lower half: where the lines are. */
    private fun shown(): IntArray {
        val r = EditorPlayerUi.placeForTest!!
        // (an emulator gives none now and then)
        val b = (0 until 8).firstNotNullOf { k -> if (k > 0) Thread.sleep(400); auto.takeScreenshot() }
        return pixels(b.copy(Bitmap.Config.ARGB_8888, false), r)
    }
    /** The same once nothing of it moves any more: the emulator draws a frame in a second or more, and what was done last comes late. */
    private fun rested(within: Long = 60_000): IntArray {
        val t = SystemClock.uptimeMillis(); var was = shown(); var same = 0
        while (same < 3 && SystemClock.uptimeMillis() - t < within) { Thread.sleep(1_500); val now = shown(); if (apart(was, now) < 20) same++ else same = 0; was = now }
        return was
    }
    private fun pixels(b: Bitmap, r: Rect): IntArray {
        val x = r.left.toInt().coerceIn(0, b.width - 2); val y = r.center.y.toInt().coerceIn(0, b.height - 2)
        val w = minOf(r.width.toInt(), b.width - x); val h = minOf((r.height / 2).toInt(), b.height - y)
        return IntArray(w * h).also { b.getPixels(it, 0, w, x, y, w, h) }
    }
    private fun apart(a: IntArray, b: IntArray) = if (a.size != b.size) Int.MAX_VALUE else a.indices.count { k -> maxOf(Math.abs(Color.red(a[k]) - Color.red(b[k])), Math.abs(Color.green(a[k]) - Color.green(b[k])), Math.abs(Color.blue(a[k]) - Color.blue(b[k]))) > 60 }

    /**
     * 3.0.60: the film played and was stopped, a line on it is marked and given tags from the panel: the film shows each at once, as it
     * stands. (Until 3.0.59 one that stood on a frame drawn ahead showed them only once it was played again.)
     */
    @Test fun a_tag_shows_on_the_film_that_stands() {
        asked()
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4_000)
            val a = act
            main {
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup(); vm.setBackgroundCardForTest(true)
                Appearance.mode = ThemeMode.LIGHT
                vm.editor.previewForTest("الحلقة 12", talk, emptyList(), null); vm.editor.convertTo(SubFormat.ASSA)
                vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4")
            }
            wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
            assertTrue("the film opened", wait(60_000) { vm.editor.playheadMs != null })
            Thread.sleep(4_000)
            // played and stopped, as a person does it, until it stands within a line
            var k = -1
            for (n in 0 until 12) {
                press("تشغيل"); Thread.sleep(2_600); press("إيقاف مؤقت"); Thread.sleep(2_500)
                val ms = vm.editor.playheadMs ?: continue
                k = talk.indexOfFirst { ms >= it.startMs + 250 && ms <= it.endMs - 250 }
                if (k >= 0) break
            }
            assertTrue("it stands within a line", k >= 0)
            val stood = vm.editor.playheadMs
            main { vm.editor.startMarking(k) }; still("الوسوم"); tap("الوسوم"); still("إزالة الوسوم")
            var before = rested(); shot("still_marked")
            for ((n, t) in listOf("مائل", "تسطير", "يتوسطه خط", "عريض").withIndex()) {
                val t0 = SystemClock.uptimeMillis()
                assertTrue(press(t))
                var changed = 0
                val came = wait(20_000) { changed = apart(before, shown()); changed > 60 }
                say("$t on the film that stands: ${if (came) "after ${SystemClock.uptimeMillis() - t0} ms" else "NOT SEEN"}, $changed pixels others; line ${k + 1} «${vm.editor.cues[k].e.text}», at ${vm.editor.playheadMs} ms, stopped at $stood")
                before = rested(); shot("still_$n")
                assertTrue(t, came)
            }
            // and a line put to the top by a tag stands there
            val top = SystemClock.uptimeMillis(); main { vm.editor.align(listOf(k), 8) }
            val went = wait(20_000) { apart(before, shown()) > 60 }
            say("put to the top: ${if (went) "after ${SystemClock.uptimeMillis() - top} ms" else "NOT SEEN"}"); rested(); shot("still_top"); assertTrue(went)
            assertEquals(stood, vm.editor.playheadMs)
        }
    }

    /** The views a film is shown in, in [v]. */
    private fun films(v: View): List<android.view.TextureView> = if (v is android.view.TextureView) listOf(v) else (v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { films(g.getChildAt(it)) } } ?: emptyList()

    /**
     * 3.0.63, and its own page 3.0.64: the film goes to it as it is, one view and one player's surface; what is chosen is seen on it while no line has
     * it yet, a touch puts it into the line as it was shown, and one step back takes it out. The line is played from its beginning to its end and over
     * and over; an example is tried on apart from the file, and put into it. How long each kind takes to be seen is written down. (By itself: «[ass] [hydra]».)
     */
    @Test fun hydra() {
        asked()
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4_000)
            val a = act
            main {
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup(); vm.setBackgroundCardForTest(true); vm.s.hydraLast = ""; vm.s.hydraWords = ""; vm.s.hydraAgain = false
                Appearance.mode = ThemeMode.DARK
                vm.editor.previewForTest("الحلقة 12", talk, emptyList(), null); vm.editor.convertTo(SubFormat.ASSA)
                vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4")
            }
            wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
            assertTrue("the film opened", wait(60_000) { vm.editor.playheadMs != null })
            val ed = vm.editor
            main { ed.selected = 3 }; still("الوسوم"); Thread.sleep(4_000); main { vm.editorHandForTest?.goTo(9_300_000) }; Thread.sleep(5_000)
            fun view(): android.view.TextureView { var v: android.view.TextureView? = null; main { v = films(a.window.decorView).single() }; return v!! }
            val one = view(); val texture = one.surfaceTexture; val opened = com.abdulrahman.hardsubocr.ui.MpvPlayer.opened; val stood = EditorPlayerUi.placeForTest!!
            // (a window of the emulator's own may lie over the app: its launcher «isn't responding»)
            for (k in 0 until 3) { if (place("HYDRA") != null) break; auto.executeShellCommand("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS").close(); Thread.sleep(2_000); tap("الأدوات"); still("HYDRA") }
            rests()
            strip("hydra_way", 24, 0.3f, 12) { tap("HYDRA") }
            still("التشغيل من بداية السطر"); val there = EditorPlayerUi.placeForTest!!
            say("HYDRA's page: the film ${stood.top.toInt()}–${stood.bottom.toInt()} → ${there.top.toInt()}–${there.bottom.toInt()}, ${there.width.toInt()} by ${there.height.toInt()}; the same view ${one === view()}, its texture ${texture === view().surfaceTexture}, films opened ${com.abdulrahman.hardsubocr.ui.MpvPlayer.opened - opened}")
            assertTrue("one view for both pages", one === view() && texture === view().surfaceTexture); assertEquals(opened, com.abdulrahman.hardsubocr.ui.MpvPlayer.opened)
            rests(); shot("hydra_page")
            val work = vm.hydra; val desk = work.desk
            /** [ask], tried until the step back; [then]: what a finger does on the film first. */
            fun tried(name: String, text: String, tags: String, then: () -> Unit = {}, ask: () -> Unit) {
                inst.sendStatus(0, android.os.Bundle().apply { putString("stream", "\n$name") })
                main { desk.fresh() }; line(3, text); val was = ed.cues[3].e.text; val lines = ed.cues.size; Thread.sleep(2_500)
                val before = rested(); val t0 = SystemClock.uptimeMillis()
                main { desk.hands.laid = AssTag.list(tags); ask() }; then()
                var n = 0; val came = wait(40_000) { n = apart(before, shown()); n > 60 }; val took = SystemClock.uptimeMillis() - t0
                Thread.sleep(2_500); val trial = rested(); rests(); shot("hydra_$name"); val m = desk.made
                say("HYDRA, $name: ${if (came) "seen after $took ms" else "NOT SEEN"}, $n pixels others; ${m?.changed} line, ${m?.count} in its place; ${m?.why ?: ""}")
                assertTrue(name, came); assertEquals(name, was, ed.cues[3].e.text); assertEquals(name, lines, ed.cues.size)
                still("تطبيق"); tap("تطبيق"); assertTrue("$name is done", wait(20_000) { desk.isDone })
                Thread.sleep(1_500); val done = rested(); val off = apart(trial, done); val now = ed.cues.size - lines + 1
                say("  in the file: $now lines, «${ed.cues[3].e.text.take(150)}»; $off pixels of the film from what was shown"); assertEquals(name, m?.count, now)
                main { ed.undo(); ed.endMarking(); ed.selected = 3 }; assertEquals("$name undone", was, ed.cues[3].e.text); assertEquals(lines, ed.cues.size); Thread.sleep(1_500)
                assertTrue("$name: $off pixels from what was shown", off < 900)
            }
            val plain = "{\\fs96}هل رأيت إلى أين ذهب؟"
            tried("tags", plain, "\\c&H4DC9FF&\\bord7\\blur5") { desk.way = HydraWay.TAGS }
            tried("change", plain, "\\fscx150\\fscy150\\c&H4DC9FF&") { desk.way = HydraWay.CHANGE; desk.ask = desk.ask.copy(t1 = 0.0, t2 = 1.0) }
            tried("letters", plain, "\\c&H3C3CFF&") { desk.way = HydraWay.GRADIENT; desk.ask = desk.ask.copy(gradient = Hydra.Gradient.LETTERS) }
            tried("stripes", plain, "\\c&H3C3CFF&") { desk.way = HydraWay.GRADIENT; desk.ask = desk.ask.copy(gradient = Hydra.Gradient.VERTICAL) }
            tried("depth", "{\\fs96\\shad14}هل رأيت إلى أين ذهب؟", "") { desk.way = HydraWay.SPECIAL; desk.special = Hydra.Special.DEPTH }
            tried("shadow", "{\\fs96\\shad14}هل رأيت إلى أين ذهب؟", "", then = {
                // drawn on the film by a finger
                Thread.sleep(3_000); val r = EditorPlayerUi.placeForTest!!; val at = SystemClock.uptimeMillis(); val x = r.center.x; val y = r.center.y; val d = r.height * 0.02f
                send(MotionEvent.ACTION_DOWN, at, x, y); for (k in 1..16) { Thread.sleep(30); send(MotionEvent.ACTION_MOVE, at, x - k * d, y - k * d) }; Thread.sleep(200); send(MotionEvent.ACTION_UP, at, x - 16 * d, y - 16 * d)
            }) { desk.way = HydraWay.SPECIAL; desk.special = Hydra.Special.SHADOW_FROM_CLIP }

            // played: from its beginning to its end, and the film comes back to where it stood; over and over, until it is stopped
            main { desk.fresh(); desk.way = HydraWay.CHANGE; desk.hands.laid = AssTag.list("\\fscx150\\fscy150\\c&H4DC9FF&") }; rests()
            val e = ed.cues[3].e
            // (a busy machine shows few of the frames: how far the film went is mpv's own word)
            val words = java.util.Collections.synchronizedList(ArrayList<Long>()); val hand = vm.editorHandForTest!!
            val slot = hand.javaClass.getDeclaredField("slot").apply { isAccessible = true }.get(hand) as com.abdulrahman.hardsubocr.ui.PlayerSlot
            (com.abdulrahman.hardsubocr.ui.MpvPlayer::class.java.getDeclaredField("mpv").apply { isAccessible = true }.get(slot.player) as MPVLib).addObserver(object : MPVLib.EventObserver {
                override fun eventProperty(property: String) {}
                override fun eventProperty(property: String, value: Long) {}
                override fun eventProperty(property: String, value: Boolean) {}
                override fun eventProperty(property: String, value: String) {}
                override fun eventProperty(property: String, value: Double) { if (property == "time-pos") words += Math.round(value * 1000) }
                override fun event(eventId: Int) {}
            })
            fun watched(ms: Long): List<Long> { val out = ArrayList<Long>(); val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { main { ed.playheadMs?.let { p -> if (out.lastOrNull() != p) out += p } }; Thread.sleep(25) }; return out }
            val at = ed.playheadMs!!; tap("التشغيل من بداية السطر"); val once = watched(e.endMs - e.startMs + 9_000)
            val far = words.toList().max()
            say("played once: ${once.size} places, from ${once.minOrNull()} to ${once.maxOrNull()}, mpv to $far (the line ${e.startMs}–${e.endMs}); it stood at $at and is at ${ed.playheadMs}")
            assertTrue("from its beginning", once.any { it in e.startMs - 60 until e.startMs + 700 }); assertTrue("to its end", far in e.endMs - 60..e.endMs + 500); assertTrue("not beyond it", once.max() <= e.endMs + 500); assertTrue("and back", kotlin.math.abs(ed.playheadMs!! - at) < 60)
            tap("تكرار السطر"); still("إيقاف التكرار"); tap("التشغيل من بداية السطر"); val over = watched((e.endMs - e.startMs) * 3 + 12_000); val times = over.zipWithNext().count { (x, y) -> y < x - 500 }
            say("over and over: $times times from its end to its beginning, within ${over.minOrNull()}–${over.maxOrNull()}"); assertTrue("$times", times >= 2); assertTrue(over.max() <= e.endMs + 500)
            tap("إيقاف مؤقت"); assertTrue("stopped", still("تشغيل السطر")); tap("إيقاف التكرار"); still("تكرار السطر")
            shot("hydra_played")

            // an example: in no file until it is put there
            val before = ed.cues.map { it.e }; val film0 = rested()
            tap("مثال"); still("إدراج المثال في الملف"); main { work.desk.fresh(); work.ed.setText(0, "{\\fs130\\an5}أهلًا وسهلًا"); work.desk.way = HydraWay.GRADIENT; work.desk.hands.laid = AssTag.list("\\c&H2FD5FF&\\bord7"); work.desk.ask = work.desk.ask.copy(gradient = Hydra.Gradient.HORIZONTAL, stripe = 6.0) }
            assertTrue("the example is on the film", wait(40_000) { apart(film0, shown()) > 200 }); Thread.sleep(3_000); rests(); shot("hydra_example"); assertEquals(before, ed.cues.map { it.e })
            // moved by a finger
            val r = EditorPlayerUi.placeForTest!!; val t0 = SystemClock.uptimeMillis(); val text = work.ed.cues[0].e.text
            send(MotionEvent.ACTION_DOWN, t0, r.center.x, r.center.y); for (k in 1..14) { Thread.sleep(40); send(MotionEvent.ACTION_MOVE, t0, r.center.x + k * r.width * 0.012f, r.center.y - k * r.height * 0.015f) }; Thread.sleep(300); shot("hydra_example_moved"); send(MotionEvent.ACTION_UP, t0, r.center.x + 14 * r.width * 0.012f, r.center.y - 14 * r.height * 0.015f); Thread.sleep(1_500)
            say("the example moved: «${work.ed.cues[0].e.text.take(90)}», the page ${if (place("تكرار السطر") != null) "where it was" else "GONE"}"); assertTrue("\\pos" in work.ed.cues[0].e.text && work.ed.cues[0].e.text != text); assertNotNull(place("تكرار السطر"))
            still("تطبيق"); tap("تطبيق"); assertTrue(wait(20_000) { work.desk.isDone }); val made = work.ed.cues.size; tap("إدراج المثال في الملف"); assertTrue("put into the file", wait(20_000) { ed.cues.size == before.size + made }); say("the example, $made lines, is in the file"); main { ed.undo(); ed.endMarking(); ed.selected = 3 }; assertEquals(before, ed.cues.map { it.e })

            // its tools, light and dark; and back, the film with it
            rests(); main { desk.fresh(); desk.way = HydraWay.TAGS; desk.hands.laid = AssTag.list("\\c&H4DC9FF&\\blur5") }; rests(); tap("الألوان"); still("من الفيديو"); rests(); shot("hydra_colors"); main { Appearance.mode = ThemeMode.LIGHT }; rests(); shot("hydra_colors_light"); main { work.panel.shut() }; Thread.sleep(3_000); shot("hydra_light")
            strip("hydra_back", 24, 0.3f, 12) { inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
            still("الوسوم"); val back = EditorPlayerUi.placeForTest!!
            say("back: the film at ${back.top.toInt()}–${back.bottom.toInt()}; the same view ${one === view()}, its texture ${texture === view().surfaceTexture}"); assertTrue(one === view() && texture === view().surfaceTexture); shot("hydra_left")
            main { Appearance.mode = ThemeMode.SYSTEM }
            say("✓ HYDRA")
        }
    }

    /** A line opened, whose last letter has points under it, slowed; and a finger on the film that goes down to the thousandths. */
    @Test fun a_line_opens_and_a_finger_goes_deep() {
        asked()
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4_000)
            val a = act
            main {
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup(); vm.setBackgroundCardForTest(true)
                Appearance.mode = ThemeMode.LIGHT
                vm.editor.previewForTest("الحلقة 12", talk.mapIndexed { k, e -> if (k == 2) e.copy(text = "..أنا ساسكي، أناشدك") else e }, emptyList(), null)
            }
            wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
            Thread.sleep(4_000)
            strip("line_opens", 20, 0.34f, 10) { main { vm.editor.selected = 2 } }; Thread.sleep(2_500); shot("line_open")
            strip("line_shuts", 20, 0.34f, 10) { main { vm.editor.selected = null } }; Thread.sleep(2_000)
            // its words alone, as large as they are
            strip("words_open", 24, 0.7f, 4, only = { b -> android.graphics.Rect(0, (b.height * 0.2f).toInt(), b.width, (b.height * 0.42f).toInt()) }) { main { vm.editor.selected = 2 } }; Thread.sleep(2_000)
            strip("words_shut", 24, 0.7f, 4, only = { b -> android.graphics.Rect(0, (b.height * 0.2f).toInt(), b.width, (b.height * 0.42f).toInt()) }) { main { vm.editor.selected = null } }; Thread.sleep(2_000)
            main { Appearance.mode = ThemeMode.DARK; vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4"); vm.editor.selected = 3 }
            assertTrue("the film opened", wait(60_000) { vm.editor.playheadMs != null })
            still("البداية هنا"); Thread.sleep(9_000)
            val r = EditorPlayerUi.placeForTest!!
            val at = SystemClock.uptimeMillis(); val x = r.center.x - r.width * 0.2f; var y = r.center.y
            val dp = a.resources.displayMetrics.density
            send(MotionEvent.ACTION_DOWN, at, x, y); Thread.sleep(3_000); shot("held_frames")
            for (goal in listOf(40f, 95f)) {
                val from = y; for (k in 1..12) { Thread.sleep(30); y = from + (r.center.y - goal * dp - from) * k / 12; send(MotionEvent.ACTION_MOVE, at, x, y) }
                for (k in 1..15) { Thread.sleep(30); send(MotionEvent.ACTION_MOVE, at, x - k * dp, y) }
                Thread.sleep(1_800); shot(if (goal < 50) "held_hundredths" else "held_thousandths"); say("the finger ${goal.toInt()} dp up: ${vm.editor.playheadMs} ms, ${vm.editor.beside(vm.editor.playheadMs ?: 0)}")
            }
            send(MotionEvent.ACTION_UP, at, x - 15 * dp, y)
            val stood = vm.editor.playheadMs; Thread.sleep(6_000)
            say("let go at $stood ms, and there after six seconds: ${vm.editor.playheadMs} ms"); assertEquals(stood, vm.editor.playheadMs)
            shot("held_let_go")
        }
    }
}
