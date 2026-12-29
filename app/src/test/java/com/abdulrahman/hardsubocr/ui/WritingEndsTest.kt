package com.abdulrahman.hardsubocr.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 3.0.56: a field written in, and its page left: nothing is written in any more, and the mark under the cursor, which stands in a
 * window of its own over the screen, is gone with it (it stayed over the settings' list, and over the other tabs).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-notnight-xxhdpi")
class WritingEndsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var tab by mutableStateOf(Tab.SETTINGS)

    private fun focused() = rule.onAllNodes(isFocused() and hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun marks() = rule.onAllNodes(isPopup(), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun settle() { rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle() }

    /** Settings, the page of Google Lens, a finger on «رمز الدولة». */
    private fun writing() {
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    vm.closeSetup(); vm.setBackgroundCardForTest(true)
                    Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {})
                }
            }
        }
        settle()
        // (by its word, not by a finger: the app's bar lies over the list's end)
        rule.onAllNodes(hasText(SettingsPage.LENS.title) and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        val field = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).onLast()
        field.performClick()
        settle()
        assertEquals("written in", 1, focused())
        assertTrue("its mark is there", marks() >= 1)
    }

    @Test fun a_page_left_takes_its_cursor_with_it() {
        writing()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(0, focused())
        assertEquals("no mark over the list", 0, marks())
    }

    @Test fun another_tab_too() {
        writing()
        rule.runOnUiThread { tab = Tab.EXTRACT }
        settle()
        assertEquals(0, focused())
        assertEquals("no mark over the other tab", 0, marks())
        rule.runOnUiThread { tab = Tab.SETTINGS }
        settle()
        assertEquals("nor when it comes back", 0, marks())
    }
}
