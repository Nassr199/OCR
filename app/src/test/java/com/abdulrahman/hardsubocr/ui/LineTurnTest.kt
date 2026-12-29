package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** 3.0.57: from line to line in the editor: the open line is one place, and the lines go through it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-night-xxhdpi")
class LineTurnTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val names = listOf("واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة", "عشرة", "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر", "خمسة عشر", "ستة عشر")
    /** Each line's picture is of one colour, told by its place. */
    private fun colour(k: Int) = android.graphics.Color.rgb(40 + (k * 53) % 200, 30 + (k * 97) % 210, 60 + (k * 31) % 180)
    private lateinit var vm: MainViewModel
    private val ed get() = vm.editor
    private val px get() = rule.activity.resources.displayMetrics.density

    private fun show(select: Int?, pictures: Boolean = true, wide: Boolean = false, lines: Int = names.size) {
        vm = MainViewModel(rule.activity.application)
        val entries = List(lines) { k -> SubEntry(10_000L + k * 3_000L, 12_000L + k * 3_000L, if (k % 3 == 1) "${names[k]}\nوسطر ثانٍ" else names[k]) }
        val pics = if (!pictures) emptyList() else entries.mapIndexed { k, e ->
            val uri = Uri.parse("content://turn/$k")
            PictureLoader.fixed[uri] = Bitmap.createBitmap(600, 90 + (k % 4) * 12, Bitmap.Config.ARGB_8888).apply { eraseColor(colour(k)) }.asImageBitmap()
            EditorPic(e.startMs, e.endMs, uri, "$k")
        }
        ed.previewForTest("الحلقة", entries, pics, select)
        val chrome = if (wide) Chrome(top = 12.dp, bottom = 24.dp, start = 100.dp, wide = true, twoPane = true, short = true) else Chrome(top = 24.dp, bottom = 102.dp, start = 0.dp, wide = false)
        rule.setContent { AppTheme { CompositionLocalProvider(LocalChrome provides chrome, LocalTabShown provides true) { EditorTab(vm) } } }
        rule.waitForIdle()
    }

    private fun box(m: SemanticsMatcher): Rect = rule.onNode(m).fetchSemanticsNode().boundsInRoot
    private fun box(name: String) = box(hasContentDescription(name))
    private val next get() = rule.onNodeWithContentDescription("السطر التالي")
    private val back get() = rule.onNodeWithContentDescription("السطر السابق")
    private fun rest() { rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle() }
    private fun header(i: Int) = hasContentDescription("السطر ${i + 1} من ${ed.cues.size}")

    /** What is on the screen at [at] (of the root). */
    private fun seen(at: Offset): Int {
        val window = rule.activity.window.decorView
        val image = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { window.draw(android.graphics.Canvas(image)) }
        return image.getPixel(at.x.toInt(), at.y.toInt())
    }
    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { abs((a shr it and 255) - (b shr it and 255)) <= 3 }

    /** [act], and then where [what] is at each of [n] frames. */
    private fun through(n: Int = 40, what: () -> Float, act: () -> Unit): List<Float> {
        rule.mainClock.autoAdvance = false
        val out = ArrayList<Float>()
        act()
        repeat(n) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); out += what() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return out
    }

    private fun pictureIs(k: Int) {
        val c = box("صورة السطر").center
        val now = seen(c)
        assertTrue("line ${k + 1}'s own picture is shown (${Integer.toHexString(now)}, not ${Integer.toHexString(colour(k))})", near(now, colour(k)))
    }

    /** The user's report: beside the list, the picture stayed the first line's while the lines went on. */
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun beside_the_list_each_line_has_its_own_picture() {
        show(2, wide = true)
        pictureIs(2)
        for (k in 3..6) { next.performClick(); rest(); assertEquals(k, ed.selected); pictureIs(k) }
        back.performClick(); rest(); pictureIs(5)
        rule.runOnUiThread { ed.selected = 12 }; rest(); pictureIs(12)
        rule.onNode(hasContentDescription("السطر 13 من 16")).assertExists()
    }

    /** How much is written in [place] (px lighter than the place, faint ones too), on the screen as the phone's renderer has it: what is not drawn anew stays as it was. */
    private fun written(place: Rect): Int {
        val window = rule.activity.window
        val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
        var said = -1
        android.view.PixelCopy.request(window, image, { said = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        check(said == android.view.PixelCopy.SUCCESS) { "PixelCopy says $said" }
        var n = 0
        for (y in place.top.toInt() until place.bottom.toInt()) for (x in place.left.toInt() until place.right.toInt()) if (image.getPixel(x, y) shr 8 and 255 > 64) n++
        return n
    }

    /** As seen on the emulator: beside the list the writing was gone for the first frames, until the next line's came. */
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun no_frame_on_the_way_is_without_writing() {
        // (lines of one height, with nothing over them that changes its own: then nothing else has the place drawn anew)
        show(2, pictures = false, wide = true); rest()
        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val inside = Rect(field.left + 14 * px, field.top + 12 * px, field.right - 14 * px, field.bottom - 12 * px)
        for (k in listOf(3, 6)) {
            if (k == 6) { rule.runOnUiThread { ed.selected = 5 }; rest() }
            val still = written(inside)
            assertTrue("something is written: $still", still > 100)
            val all = through(n = 24, what = { written(inside).toFloat() }) { next.performClick() }
            assertTrue("line ${k + 1}: ${all.map { it.toInt() }} (at rest $still)", all.first() > still * 0.9f && all.all { it > still * 0.2f })
        }
    }

    /** 3.0.58, as the emulator had it back from the whole screen: a line shut in the frame the list is made in. The list was sent to line -1, and the app with it. */
    @Test fun a_line_shut_as_the_list_is_made_is_nothing_to_go_to() {
        rule.mainClock.autoAdvance = false
        show(10)
        rule.runOnUiThread { ed.selected = null }
        repeat(4) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        rule.mainClock.autoAdvance = true
        rest()
        rule.onNode(hasText("ثلاثة")).assertExists()
        assertEquals(null, ed.selected)
    }

    @Test fun in_the_list_each_line_has_its_own_picture() {
        show(2)
        pictureIs(2)
        for (k in 3..5) { next.performClick(); rest(); assertEquals(k, ed.selected); pictureIs(k) }
        back.performClick(); rest(); pictureIs(4)
    }

    @Test fun the_open_line_stays_where_it_is_while_lines_go_through_it() {
        show(4)
        // in the middle of the screen, with cards over it
        rule.onNode(header(4)).performTouchInput { down(center); moveBy(Offset(0f, 60f)); repeat(12) { moveBy(Offset(0f, 30f)) }; advanceEventTime(200); up() }
        rest()
        val stands = box("السطر التالي").top
        assertTrue("the open line is well down the screen: $stands", stands > 200 * px)
        assertTrue("the line before is over it", box(hasText("أربعة")).bottom < stands)
        for (way in listOf(true, true, false, true)) {
            val to = ed.selected!! + if (way) 1 else -1
            val places = through(what = { box("السطر التالي").top }) { (if (way) next else back).performClick() }
            assertTrue("it does not move by a pixel and a half on its way to line ${to + 1}: $places", places.all { abs(it - stands) <= 1.5f })
            assertEquals(to, ed.selected)
            rule.onNode(header(to)).assertExists()
        }
        // at rest each line is there once: the open one, and the cards of the others
        rest()
        rule.onAllNodesWithText(names[ed.selected!! - 1], substring = true).assertCountEquals(1)
        rule.onAllNodesWithText(names[ed.selected!!], substring = true).assertCountEquals(1)
        assertTrue("the line that was left lies over it now", box(hasText(names[ed.selected!! - 1], substring = true)).bottom <= stands)
    }

    /** From a card to the open line and back there is no frame in which anything jumps: what lies under it says it. */
    @Test fun a_line_opens_out_of_its_card_and_shuts_into_it_without_a_jump() {
        show(null)
        val under = { box(hasText("ثلاثة")).top }
        val was = under()
        val opens = through(what = { rule.onAllNodesWithText("ثلاثة").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top ?: Float.NaN }) { rule.onNodeWithText("اثنان", substring = true).performClick() }.filterNot { it.isNaN() }
        assertEquals("the first frame is the last one that was there", was, opens.first(), 2f)
        assertTrue("no frame goes further than a hand could: ${opens.map { (it / px).toInt() }}", opens.zipWithNext().all { (a, b) -> abs(a - b) < 60 * px })
        rest()
        rule.onNode(header(1)).assertExists()
        val open = under()
        val shuts = through(what = under) { rule.onNodeWithContentDescription("إغلاق السطر").performClick() }
        assertEquals("nor on the way back", open, shuts.first(), 2f)
        assertTrue("${shuts.map { (it / px).toInt() }}", shuts.zipWithNext().all { (a, b) -> b <= a + 1f && a - b < 90 * px })
        rest()
        assertEquals(null, ed.selected)
        rule.onAllNodes(hasContentDescription("السطر التالي")).assertCountEquals(0)
        rule.onAllNodesWithText("اثنان", substring = true).assertCountEquals(1)
    }

    @Test fun writing_goes_on_in_the_next_line() {
        show(3)
        rule.onNode(hasSetTextAction()).performClick()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        next.performClick(); rest()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        rule.onNode(hasSetTextAction()).performTextInput(" وأكثر")
        rule.waitForIdle()
        assertEquals("written at the end of the line that is open", "خمسة\nوسطر ثانٍ وأكثر", ed.cues[4].e.text)
        assertEquals("the one that was left is as it was", "أربعة", ed.cues[3].e.text)
        back.performClick(); rest()
        rule.onNode(hasSetTextAction() and hasText("أربعة")).assertExists()
    }

    @Test fun lines_made_and_unmade_leave_the_open_one_in_its_place() {
        show(4)
        val stands = box("السطر التالي").top
        fun still(what: String, selected: Int, count: Int, act: () -> Unit) {
            val places = through(what = { box("السطر التالي").top }) { rule.runOnUiThread { act() } }
            assertTrue("$what: $places", places.all { abs(it - stands) <= 1.5f })
            assertEquals(what, selected, ed.selected); assertEquals(what, count, ed.cues.size)
            rule.onNode(header(selected)).assertExists()
            rest()
        }
        still("a line after it", 5, 17) { ed.insertAfter(4) }
        still("undone", 4, 16) { ed.undo() }
        still("one before it", 4, 17) { ed.insertBefore(4) }
        still("undone", 4, 16) { ed.undo() }
        still("made two", 4, 17) { ed.split(4) }
        still("made one", 4, 16) { ed.mergeNext(4) }
        still("taken away", 4, 15) { ed.delete(4) }
        still("undone", 4, 16) { ed.undo() }
        still("done again", 4, 15) { ed.redo() }
    }

    @Test fun a_finger_held_on_the_arrow_goes_through_the_lines() {
        show(2)
        // (the arrows' own glass swells under the finger: the name beside them tells where the line is)
        fun name() = rule.onNode(hasContentDescription(" من 16", substring = true)).fetchSemanticsNode().boundsInRoot.top
        val stands = name()
        rule.mainClock.autoAdvance = false
        next.performTouchInput { down(center) }
        repeat(95) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); assertEquals(stands, name(), 1.5f) }
        next.performTouchInput { up() }
        rule.mainClock.advanceTimeByFrame()
        val at = ed.selected!!
        assertTrue("several lines in a second and a half: ${at - 2}", at - 2 in 4..7)
        rule.mainClock.autoAdvance = true
        rest()
        assertEquals("and it stops as the finger lifts", at, ed.selected)
        pictureIs(at)
    }

    /** A line that has been put right stays open, among those to review, until it is left; and the arrows lead from one of them to the next. */
    @Test fun among_the_lines_to_review_the_open_one_stays_till_it_is_left() {
        show(null, pictures = false)
        rule.runOnUiThread { ed.setText(3, ""); ed.setText(9, ""); ed.selected = null }
        rule.waitForIdle()
        rule.onNodeWithText("للمراجعة 2").performClick(); rest()
        rule.runOnUiThread { ed.selected = 3 }; rest()
        rule.onNode(hasSetTextAction()).performTextInput("صار فيه نص")
        rest()
        rule.onNode(hasSetTextAction() and hasText("صار فيه نص")).assertExists()
        rule.onNode(header(3)).assertExists()
        next.performClick(); rest()
        assertEquals("on to the next of them", 9, ed.selected)
        rule.onAllNodesWithText("صار فيه نص").assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-xxhdpi") fun the_list_beside_moves_only_as_far_as_it_must() {
        show(1, wide = true)
        fun row(k: Int) = rule.onAllNodesWithText("${k + 1}").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        val was = row(1)!!
        next.performClick(); rest()
        assertEquals("the next line was in view: nothing moves", was, row(1)!!, 1f)
        repeat(6) { next.performClick(); rest() }
        val foot = rule.activity.window.decorView.height
        val here = row(8)
        assertTrue("the open line's row is in view, with the one after it: $here of $foot", here != null && here > 90 * px && here < foot - 60 * px)
    }
}
