package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Color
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
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.ui.EditorPlayerUi
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.62, on a real Android with the app's own player (.github/workflows/frames.yml, "[inside]", its films by tools/inside.sh): a film with
 * subtitles inside it, one of them chosen and opened in the font that came with it; and a colour of the film for the letters of a line.
 */
@RunWith(AndroidJUnit4::class)
class FilmSubsOnDeviceTest {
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
        val a = act; var r: T? = null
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
    private fun tap(t: String): Boolean {
        val c = place(t)?.center ?: return false.also { say("not on the screen: $t") }
        val at = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, at, c.x, c.y); Thread.sleep(60); send(MotionEvent.ACTION_UP, at, c.x, c.y)
        return true
    }
    private fun file(name: String) = File(inst.targetContext.filesDir, "player_panel_$name")
    private fun photo(): Bitmap = (0 until 8).firstNotNullOf { k -> if (k > 0) Thread.sleep(400); auto.takeScreenshot() }.copy(Bitmap.Config.ARGB_8888, false)
    private fun shot(name: String) { photo().let { b -> file("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private lateinit var vm: MainViewModel
    private fun main(run: () -> Unit) = inst.runOnMainSync(run)
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (until()) return true; Thread.sleep(40) }; return false }
    private fun still(t: String, within: Long = 25_000): Boolean {
        var last: Rect? = null; var since = 0L
        val there = wait(within) { val now = place(t); val at = SystemClock.uptimeMillis(); if (now == null || now != last) { last = now; since = at }; Thread.sleep(120); now != null && at - since > 1_100 }
        if (!there) say("not standing still: $t")
        return there
    }
    /** Nothing on the screen moves any more: the emulator draws a frame in a second or more, and a finger would be ahead of what it goes to. */
    private fun rests() { var was = photo(); for (k in 0 until 40) { Thread.sleep(1_500); val now = photo(); if (now.sameAs(was)) return; was = now }; say("it does not come to rest") }
    private fun film(name: String): File { Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1"); return File(inst.targetContext.filesDir, name).also { Assume.assumeTrue(it.exists()) } }
    private fun begins(light: Boolean, then: () -> Unit) {
        Thread.sleep(4_000)
        val a = act
        main { vm = ViewModelProvider(a)[MainViewModel::class.java]; vm.closeSetup(); vm.setBackgroundCardForTest(true); vm.chooseEditorAss(false); Appearance.mode = if (light) ThemeMode.LIGHT else ThemeMode.DARK; then() }
        wait(60_000) { (place("الأدوات") != null).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } } }
    }

    @Test fun a_film_with_subtitles_inside_it() {
        val film = film("inside.mkv")
        ActivityScenario.launch(MainActivity::class.java).use {
            var t0 = 0L
            begins(light = false) { t0 = SystemClock.uptimeMillis(); vm.editor.openVideoOnly(Uri.fromFile(film), "الحلقة 12.mkv") }
            assertTrue("found", wait(30_000) { vm.filmSubs.all.size == 2 })
            assertTrue("with a line of each", wait(30_000) { vm.filmSubs.all.all { it.sample != null } })
            for (o in vm.filmSubs.all) say("inside: ${o.sign} «${o.name}» «${o.note}» «${o.sample}»")
            assertTrue("the film opened", wait(60_000) { vm.editor.playheadMs != null })
            Thread.sleep(5_000); shot("inside_list")
            // the Arabic one: its styles, and the letters of the font that came with it
            val (ar, en) = vm.filmSubs.all
            t0 = SystemClock.uptimeMillis(); main { vm.filmSubs.want(ar) }
            assertTrue("opened", wait(30_000) { vm.editor.cues.size == 22 }); say("the Arabic one opened after ${SystemClock.uptimeMillis() - t0} ms: ${vm.editor.format}, ${vm.editor.styles.map { it.name + " " + it.font }}, ${vm.editor.fileName}")
            assertEquals(SubFormat.ASSA, vm.editor.format); assertEquals(600L to 2_500L, vm.editor.cues[0].e.startMs to vm.editor.cues[0].e.endMs)
            assertTrue("its font", wait(30_000) { vm.fonts.film.any { it.name.startsWith("Amiri") } }); say("the film's fonts: ${vm.fonts.film.map { it.name }}; Amiri is ${vm.fonts.find("Amiri")?.from}")
            Thread.sleep(3_000); main { vm.editor.selected = 0 }; Thread.sleep(3_000); main { vm.editorHandForTest?.goTo(1_500_000) }; Thread.sleep(6_000); shot("inside_open")
            // again without it, the letters are others: what is seen is that font
            val r = EditorPlayerUi.placeForTest!!
            fun lines(): IntArray { val b = photo(); val y = (r.top + r.height * 0.55f).toInt(); val h = (r.height * 0.43f).toInt(); return IntArray(r.width.toInt() * h).also { b.getPixels(it, 0, r.width.toInt(), r.left.toInt(), y, r.width.toInt(), h) } }
            val with = lines(); main { vm.fonts.needs(emptySet()) }; Thread.sleep(6_000); val without = lines()
            val other = with.indices.count { k -> Math.abs(Color.green(with[k]) - Color.green(without[k])) > 60 }; say("without the film's font $other points of ${with.size} are others"); shot("inside_without")
            main { vm.fonts.needs(vm.editor.fontsUsed()) }; assertTrue("$other", other > 300)
            // the tool, and the other one from there
            main { vm.editor.selected = null }; Thread.sleep(2_000); tap("الأدوات"); still("الترجمات المضمّنة"); shot("inside_menu"); tap("الترجمات المضمّنة"); still("رجوع"); Thread.sleep(1_500); shot("inside_tool")
            t0 = SystemClock.uptimeMillis(); main { vm.filmSubs.want(en) }
            assertTrue("the English one", wait(30_000) { vm.editor.format == SubFormat.SUBRIP && vm.editor.cues.size == 22 }); say("the English one after ${SystemClock.uptimeMillis() - t0} ms: «${vm.editor.cues[0].e.text}» at ${vm.editor.cues[0].e.startMs}")
            assertEquals(604L to 2_507L, vm.editor.cues[0].e.startMs to vm.editor.cues[0].e.endMs); Thread.sleep(4_000); shot("inside_other")
            // an MP4 with one, picked where a subtitle's file is asked for
            val one = film("one.mp4"); t0 = SystemClock.uptimeMillis(); main { vm.editor.openFile(Uri.fromFile(one)) { say("not opened: $it") } }
            assertTrue("of an MP4", wait(30_000) { vm.editor.video == Uri.fromFile(one) && vm.editor.cues.size == 22 }); say("of an MP4 after ${SystemClock.uptimeMillis() - t0} ms: «${vm.editor.cues[2].e.text}» at ${vm.editor.cues[2].e.startMs}")
            Thread.sleep(6_000); shot("inside_mp4"); say("✓ inside")
        }
    }

    private val words = listOf("لم أنظر إلى أحد غيرك قط", "أعرف ذلك", "كنا نظن أن الشتاء لن ينتهي\nلكن الربيع جاء في موعده", "هل رأيت إلى أين ذهب؟", "سأعود قبل أن تغيب الشمس")

    /** «من الفيديو» among the tags of an open line, and a finger on the film: until 3.0.61 it played the film, and nothing was taken. */
    @Test fun a_colour_of_the_film_for_a_line() {
        val film = film("talk.mp4")
        ActivityScenario.launch(MainActivity::class.java).use {
            begins(light = true) {
                vm.editor.previewForTest("الحلقة 12", List(20) { k -> SubEntry(600L + k * 2_620, 2_500L + k * 2_620, words[k % words.size]) }, emptyList(), null); vm.editor.convertTo(SubFormat.ASSA)
                vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4")
            }
            assertTrue("the film opened", wait(60_000) { vm.editor.playheadMs != null })
            Thread.sleep(4_000); main { vm.editor.selected = 3 }; still("الوسوم"); Thread.sleep(3_000)
            rests(); tap("الوسوم"); wait(30_000) { place("الألوان") != null }; rests(); tap("الألوان"); wait(30_000) { place("من الفيديو") != null }; rests()
            val stood = vm.editor.playheadMs; val was = vm.editor.cues[3].e.text
            // where the film has the most colour, alike all around
            val r = EditorPlayerUi.placeForTest!!; val whole = photo(); val hsv = FloatArray(3); var most = -1f; var x = 0f; var y = 0f
            fun far(a: Int, b: Int) = maxOf(Math.abs(Color.red(a) - Color.red(b)), Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b)))
            for (across in 10..90 step 2) for (down in 14..72 step 2) {
                val px = (r.left + r.width * across / 100).toInt(); val py = (r.top + r.height * down / 100).toInt(); val c = whole.getPixel(px, py); Color.colorToHSV(c, hsv)
                if (hsv[1] * hsv[2] > most && listOf(-6 to 0, 6 to 0, 0 to -6, 0 to 6).all { (a, b) -> far(c, whole.getPixel(px + a, py + b)) <= 10 }) { most = hsv[1] * hsv[2]; x = px.toFloat(); y = py.toFloat() }
            }
            val there = whole.getPixel(x.toInt(), y.toInt())
            tap("من الفيديو"); assertTrue("a finger on the film is waited for", wait(20_000) { vm.tags.picking }); rests(); shot("dropper_waits")
            val at = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, at, x - 40, y); for (k in 1..10) { Thread.sleep(60); send(MotionEvent.ACTION_MOVE, at, x - 40 + 4 * k, y) }
            Thread.sleep(2_000); shot("dropper_held"); send(MotionEvent.ACTION_UP, at, x, y)
            assertTrue("taken", wait(20_000) { vm.editor.cues[3].e.text != was })
            Thread.sleep(3_000); shot("dropper_taken")
            val now = vm.editor.cues[3].e.text
            val c = Regex("\\\\1?c&H([0-9A-Fa-f]{6})&").find(now)?.groupValues?.get(1)?.toInt(16) ?: -1
            val far = far(Color.rgb(c and 0xFF, c shr 8 and 0xFF, c shr 16 and 0xFF), there)
            say("taken from the film: «$now», the film there ${"%06X".format(there and 0xFFFFFF)}, $far apart; stood at $stood, stands at ${vm.editor.playheadMs}")
            assertTrue("$now, $far", c >= 0 && far <= 12); assertEquals(stood, vm.editor.playheadMs)
            // (and a touch on the film is one on the player again)
            Thread.sleep(1_000); assertTrue("not taken twice", !vm.tags.picking); say("✓ dropper")
        }
    }
}
