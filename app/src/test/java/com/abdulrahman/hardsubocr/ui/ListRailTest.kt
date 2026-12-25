package com.abdulrahman.hardsubocr.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 3.0.56: the grip at the side of a long list: from its first line to its last in one movement, and to any place between. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-night-xxhdpi")
class ListRailTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val list = LazyListState()
    private val hold = RailHold()
    private val lines = mutableIntStateOf(2_000)
    private val said = ArrayList<Int>()
    private val grip get() = rule.onNode(hasContentDescription("شريط التنقل السريع"))

    /** Lines of two heights, as those of one row of words and of two. */
    private fun show(right: Boolean = false) {
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.size(411.dp, 600.dp)) {
                        LazyColumn(Modifier.fillMaxSize(), state = list) { items(lines.intValue, key = { it }) { Box(Modifier.height(if (it % 3 == 0) 110.dp else 84.dp)) { Text("$it") } } }
                        ListRail(list, remember { hold }, right) { said += it; "السطر ${it + 1}" to "" }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun frames(n: Int) { rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; repeat(n) { rule.mainClock.advanceTimeByFrame() } }
    private fun pull(dp: Float, steps: Int = 20) = repeat(steps) { grip.performTouchInput { moveBy(Offset(0f, (dp / steps).dp.toPx())) }; frames(1) }

    @Test fun from_the_first_line_to_the_last() {
        show()
        grip.performTouchInput { down(center) }; frames(2)
        assertTrue(hold.held)
        assertEquals("taken, nothing moves", 0, list.firstVisibleItemIndex)
        // the track is 600 dp less its ends, and the grip 46: half of the way
        val way = 600f - 8 - 46
        pull(way / 2); frames(2)
        assertEquals("half of the way is half of the lines", 1_000f, list.firstVisibleItemIndex.toFloat(), 12f)
        assertEquals("and that line is said", 1_000f, said.last().toFloat(), 12f)
        pull(way / 2 + 60); frames(2)
        assertFalse("its end", list.canScrollForward)
        assertEquals(1_999, list.layoutInfo.visibleItemsInfo.last().index)
        // past the end the finger pulls nothing: turned back, the grip is under it again
        pull(-60f); frames(2)
        pull(-way); frames(2)
        assertFalse("and back to the beginning", list.canScrollBackward)
        grip.performTouchInput { up() }; frames(2)
        assertFalse(hold.held)
        assertFalse("left where it was put, for a while", hold.lets)
    }

    @Test fun small_steps_go_line_by_line() {
        show()
        rule.runOnUiThread { list.requestScrollToItem(700) }; frames(3)
        grip.performTouchInput { down(center) }; frames(2)
        val at = list.firstVisibleItemIndex
        assertEquals("taken where it is", 700f, at.toFloat(), 1f)
        pull(3f, 3); frames(2)
        assertEquals("three dp are eleven lines", at + 11f, list.firstVisibleItemIndex.toFloat(), 2.5f)
        grip.performTouchInput { up() }
    }

    @Test fun a_short_list_has_none() {
        lines.intValue = 9
        show()
        grip.assertDoesNotExist()
        rule.runOnUiThread { lines.intValue = 400 }; frames(20)
        grip.assertExists()
    }

    @Test fun it_follows_the_list() {
        show(right = true)
        val top = grip.fetchSemanticsNode().positionInRoot.y
        rule.runOnUiThread { list.dispatchRawDelta(400_000f) }; frames(4)
        val low = grip.fetchSemanticsNode().positionInRoot.y
        assertTrue("$top, then $low", low > top + 300)
    }
}
