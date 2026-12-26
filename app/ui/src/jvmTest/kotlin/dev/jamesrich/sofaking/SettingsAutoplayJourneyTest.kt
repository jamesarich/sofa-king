package dev.jamesrich.sofaking

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import java.io.File
import kotlin.test.Test

/**
 * The Autoplay next episode switch (#814) on the TV: Settings > Library and DVR lists it after the skip choices, on by
 * default, OK flips it without leaving the row, and the page shows it as left after Back and back in.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsAutoplayJourneyTest {
    @Test
    fun `OK on Autoplay next episode turns it off and the page keeps it off`() =
        runSofaKing(tv = true, File("build/journeys", "settings-autoplay")) {
            assertFocused("a guide cell") { it?.startsWith("Show at") == true }
            keys("Back", "Back", "Right", "Right", "Right", "Right")
            assertFocused("Settings")
            keys("OK")
            openLibraryPage()
            reachAutoplay()
            assertSwitch(on = true, "Autoplay next episode starts on")
            keys("OK")
            assertFocused(AUTOPLAY) { it?.startsWith(AUTOPLAY) == true }
            assertSwitch(on = false, "OK turned Autoplay next episode off")
            keys("Back")
            assertFocused(LIBRARY_ROW) { it?.startsWith(LIBRARY_ROW) == true }
            keys("OK")
            reachAutoplay()
            assertSwitch(on = false, "the page lost the switch's state")
            keys("OK")
            assertSwitch(on = true, "a second OK turned Autoplay next episode back on")
        }

    /** Down through Settings' pages to Library and DVR, and OK opens it. */
    private fun AppDriver.openLibraryPage() {
        repeat(MAX_PAGES) { if (focusedLabel()?.startsWith(LIBRARY_ROW) != true) keys("Down") }
        assertFocused(LIBRARY_ROW) { it?.startsWith(LIBRARY_ROW) == true }
        keys("OK")
    }

    /** Down from where the page opens, through its choices, to the switch. */
    private fun AppDriver.reachAutoplay() {
        repeat(MAX_ROWS) { if (focusedLabel()?.startsWith(AUTOPLAY) != true) keys("Down") }
        assertFocused(AUTOPLAY) { it?.startsWith(AUTOPLAY) == true }
    }

    /** Whether the focused row's switch is [on], the screen saved with [reason] when it is not. */
    private fun AppDriver.assertSwitch(on: Boolean, reason: String) {
        val matcher = if (on) isFocused() and isOn() else isFocused() and isOff()
        waitFor(reason, AppDriver.SETTLE_MS) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        const val LIBRARY_ROW = "Library and DVR"
        const val AUTOPLAY = "Autoplay next episode"
        const val MAX_PAGES = 6
        const val MAX_ROWS = 4
    }
}
