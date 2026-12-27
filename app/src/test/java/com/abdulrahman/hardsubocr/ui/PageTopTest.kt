package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 3.0.57: a page goes on to the very top of the screen, and under its own head where that stays. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-port-notnight-xhdpi")
class PageTopTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val px get() = rule.activity.resources.displayMetrics.density

    /** The screen as the phone's renderer draws it, its blurs included. */
    private fun picture(): Bitmap {
        val w = rule.activity.window.decorView
        val b = Bitmap.createBitmap(w.width, w.height, Bitmap.Config.ARGB_8888)
        var said = -1
        android.view.PixelCopy.request(rule.activity.window, b, { said = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(android.view.PixelCopy.SUCCESS, said)
        return b
    }
    /** How much red is seen over white at [y] dp: 0 none, 1 all of it. */
    private fun Bitmap.red(y: Float, x: Float = 200f) = 1f - android.graphics.Color.green(getPixel((x * px).toInt(), (y * px).toInt())) / 255f

    /** What the user showed: a large part of the top was left empty. The page is seen up to the first row of the screen, fainter there, and nowhere cut. */
    @Test fun a_page_is_seen_to_the_top_of_the_screen() {
        lateinit var list: LazyListState
        rule.setContent {
            list = androidx.compose.foundation.lazy.rememberLazyListState()
            Box(Modifier.fillMaxSize().background(Color.White)) {
                LazyColumn(Modifier.fillMaxSize().underStatus(30.dp) { list.gone() }, list, contentPadding = PaddingValues(top = 40.dp)) {
                    items(3) { Spacer(Modifier.fillMaxWidth().height(700.dp).background(Color.Red)) }
                }
            }
        }
        rule.waitForIdle()
        val rest = picture()
        assertEquals("at rest nothing is changed", 0f, rest.red(39f), 0.01f)
        assertEquals(1f, rest.red(41f), 0.01f)
        rule.runOnIdle { runBlocking { list.scrollToItem(0, (300 * px).toInt()) } }
        rule.waitForIdle()
        val gone = picture()
        assertTrue("seen in the first row of the screen: ${gone.red(0.5f)}", gone.red(0.5f) > 0.5f)
        assertTrue("and less of it there, for the clock: ${gone.red(12f)}", gone.red(12f) < 0.8f)
        assertEquals("all of it under the clock's line", 1f, gone.red(50f), 0.01f)
        var last = gone.red(0.5f)
        for (y in 1..100) { val now = gone.red(y * 0.5f); assertTrue("no line at ${y * 0.5f} dp: $last, then $now", kotlin.math.abs(now - last) < 0.05f); last = now }
    }

    private var high by mutableStateOf(120)
    private lateinit var list: LazyListState
    private var touched = ""
    private val field = BringIntoViewRequester()
    private lateinit var scope: kotlinx.coroutines.CoroutineScope

    private fun headed() {
        rule.setContent {
            list = androidx.compose.foundation.lazy.rememberLazyListState()
            scope = androidx.compose.runtime.rememberCoroutineScope()
            Headed(Modifier.fillMaxSize().background(Color.White), head = { Spacer(Modifier.fillMaxWidth().height(high.dp).testTag("head")) }) { room ->
                LazyColumn(Modifier.fillMaxSize().underHead(room) { list.gone() }, list, contentPadding = room.over(top = 10.dp)) {
                    items(30) { k ->
                        Spacer(
                            Modifier.fillMaxWidth().height(100.dp).testTag("row$k").background(if (k % 2 == 0) Color.Red else Color(0xFFFF4040))
                                .clickable { touched += "$k " }.then(if (k == 5) Modifier.bringIntoViewRequester(field) else Modifier)
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }
    private fun top(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y / px

    @Test fun the_rows_begin_under_the_head_and_go_on_under_it_to_the_top() {
        headed()
        assertEquals(130f, top("row0"), 0.6f)
        // a head that grows (a find bar opened in it) takes the rows down with it, in the same frame
        rule.runOnIdle { high = 180 }
        rule.waitForIdle()
        assertEquals(190f, top("row0"), 0.6f)
        rule.runOnIdle { high = 120; runBlocking { list.scrollToItem(3) } }
        rule.waitForIdle()
        assertEquals("a row gone to is under the head's edge, not behind it", 130f, top("row3"), 0.6f)
        val b = picture()
        assertTrue("the rows before it are seen behind the head: ${b.red(60f)}", b.red(60f) in 0.25f..0.6f)
        assertTrue("up to the top of the screen: ${b.red(0.5f)}", b.red(0.5f) > 0.25f)
    }

    /** What lies behind the head is not touched through it. */
    @Test fun a_touch_on_the_head_stays_on_it() {
        headed()
        rule.runOnIdle { runBlocking { list.scrollToItem(4) } }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { down(Offset(200 * px, 60 * px)); advanceEventTime(40); up() }
        rule.waitForIdle()
        assertEquals("", touched)
        rule.onRoot().performTouchInput { down(Offset(200 * px, 160 * px)); advanceEventTime(40); up() }
        rule.waitForIdle()
        assertEquals("4 ", touched)
    }

    /** A field that is written in while it is partly behind the head comes out from under it. */
    @Test fun what_is_written_in_is_brought_out_from_behind_the_head() {
        headed()
        rule.runOnIdle { runBlocking { list.scrollToItem(5, (60 * px).toInt()) } }
        rule.waitForIdle()
        assertEquals(70f, top("row5"), 0.6f)
        rule.runOnIdle { scope.launch { field.bringIntoView() } }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        assertTrue("below the head: ${top("row5")}", top("row5") >= 119.4f)
        // and one below the screen comes only as far as it is seen
        rule.runOnIdle { runBlocking { list.scrollToItem(0) } }
        rule.waitForIdle()
        rule.runOnIdle { scope.launch { field.bringIntoView() } }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        assertTrue("within the screen: ${top("row5")}", top("row5") in 119.4f..700.6f)
    }
}
