package dev.jamesrich.sofaking

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import java.io.File
import kotlin.test.Test

/**
 * A movie collection on the TV (#781): the movie grid's collection filter narrows it to the collection's movies, a
 * movie's page lists the rest of its collection in a row, and Back from one of them returns to its card in that row.
 */
@OptIn(ExperimentalTestApi::class)
class CollectionsJourneyTest {
    @Test
    fun `the collection filter narrows the grid and a movie's page lists the rest of its collection`() =
        runSofaKing(tv = true, File("build/journeys", "collections"), FakeServer(collections = true)) {
            assertFocused("a guide cell") { it?.startsWith("Show at") == true }
            keys("Back", "Back", "Right", "OK", "Down", "Right")
            assertFocused("Movies 30")
            keys("OK")
            assertFocused("Movie 1, 1990")
            assertShows("Movie 4, 1993")
            keys("Up", "Right", "Right")
            assertFocused("All collections")
            keys("OK", "Down")
            assertFocused("Trilogy")
            keys("OK")
            assertShows("3 items")
            assertGone("Movie 4, 1993")
            keys("Down")
            assertFocused("a movie of the collection") { it?.startsWith("Movie ") == true }
            val opened = focusedLabel()
            keys("OK")
            assertFocused("Play")
            // Down from Play through the page's buttons to the collection's row, which leaves out the movie itself.
            repeat(MAX_ROWS) { if (focusedLabel()?.startsWith("Movie ") != true) keys("Down") }
            assertFocused("a card of the collection's row") { it?.startsWith("Movie ") == true && it != opened }
            assertShows("Trilogy")
            val other = focusedLabel()
            keys("OK")
            assertFocused("Play")
            keys("Back")
            assertFocused(other)
        }

    @Test
    fun `a library without collections offers no filter and a movie's page has no row`() =
        runSofaKing(tv = true, File("build/journeys", "no-collections")) {
            assertFocused("a guide cell") { it?.startsWith("Show at") == true }
            keys("Back", "Back", "Right", "OK", "Down", "Right", "OK")
            assertFocused("Movie 1, 1990")
            assertGone("All collections")
        }

    private fun AppDriver.assertShows(text: String) =
        waitFor("\"$text\" on screen", AppDriver.SETTLE_MS) { shown(text) }

    private fun AppDriver.assertGone(text: String) =
        waitFor("\"$text\" off screen", AppDriver.SETTLE_MS) { !shown(text) }

    private fun AppDriver.shown(text: String) = ui.onAllNodes(
        hasText(text, substring = true) or hasContentDescription(text, substring = true),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()

    private companion object {
        const val MAX_ROWS = 6
    }
}
