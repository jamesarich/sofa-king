package dev.jamesrich.sofaking.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jamesrich.sofaking.ui.theme.SofaKingTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class UpNextCardTest {
    private fun card(counting: Boolean) = runSkikoComposeUiTest(Size(1280f, 720f), Density(1f)) {
        setContent {
            SofaKingTheme {
                Box(Modifier.fillMaxSize()) {
                    UpNextCard(
                        VodUpNext("Chapter 2", "Show · S1 E2"),
                        secondsLeft = 7,
                        pointerDriven = true,
                        onPlay = {},
                        onCancel = {},
                        counting = counting,
                    )
                }
            }
        }
        onNodeWithText("Chapter 2").assertIsDisplayed()
        onNodeWithText("Play now").assertIsDisplayed()
        assertEquals(if (counting) 1 else 0, onAllNodesWithText("Playing in 7 s").fetchSemanticsNodes().size)
    }

    @Test
    fun `the Up next card counts down to the next episode`() = card(counting = true)

    @Test
    fun `with Autoplay next episode off the card shows no countdown and waits for Play now`() = card(counting = false)
}
