package dev.jamesrich.sofaking

import dev.jamesrich.sofaking.data.IntroSpan
import dev.jamesrich.sofaking.data.ItemKind
import dev.jamesrich.sofaking.data.MediaItem
import dev.jamesrich.sofaking.data.MediaItemDetail
import dev.jamesrich.sofaking.data.SkipMode
import dev.jamesrich.sofaking.data.Skips
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WebSkipTest {
    private val episode = MediaItemDetail(
        MediaItem("e1", "lib", ItemKind.EPISODE, "Pilot"),
        intro = IntroSpan(30_000, 90_000),
        credits = IntroSpan(1_700_000, 1_800_000),
    )

    @Test
    fun `the intro offers a button by default and skips itself when set to`() {
        val button = assertNotNull(skipToWeb(episode, 45_000, 1_800_000, Skips()))
        assertEquals("intro", button.kind)
        assertEquals(90_000.0, button.endMs)
        assertEquals(false, button.auto)
        assertEquals(true, skipToWeb(episode, 45_000, 1_800_000, Skips(intros = SkipMode.AUTO))?.auto)
        assertNull(skipToWeb(episode, 45_000, 1_800_000, Skips(intros = SkipMode.OFF)))
        assertNull(skipToWeb(episode, 100_000, 1_800_000, Skips()), "between the intro and the credits")
    }

    @Test
    fun `credits run to the end only when the item's length says so`() {
        assertEquals(true, skipToWeb(episode, 1_750_000, 1_800_000, Skips())?.runsToEnd)
        assertEquals(false, skipToWeb(episode, 1_750_000, 2_400_000, Skips())?.runsToEnd, "a scene after them")
        assertEquals(false, skipToWeb(episode, 1_750_000, 0, Skips())?.runsToEnd, "length unknown")
        assertEquals("credits", skipToWeb(episode, 1_750_000, 0, Skips())?.kind)
    }
}
