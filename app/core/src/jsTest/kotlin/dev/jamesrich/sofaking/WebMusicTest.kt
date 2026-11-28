package dev.jamesrich.sofaking

import dev.jamesrich.sofaking.data.ItemKind
import dev.jamesrich.sofaking.data.MediaItem
import dev.jamesrich.sofaking.data.MusicQueue
import dev.jamesrich.sofaking.data.Repeat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class WebMusicTest {
    private val songs = listOf("One", "Two", "Three").mapIndexed { i, title ->
        MediaItem("s$i", "music", ItemKind.TRACK, title)
    }
    private fun web(item: MediaItem) = WebItem(
        item.id, item.libraryId, "track", item.title, null, null, null, null, null, null, null,
        playable = true, children = 0, unwatched = 0, positionMs = 0.0, watched = false, progress = null,
    )

    @Test
    fun `a queue lists its songs in the order they play with the one playing now`() {
        val queue = assertNotNull(MusicQueue.of(songs, start = "s1"))
        val listed = queueToWeb(queue, ::web)
        assertEquals(listOf("One", "Two", "Three"), listed.songs.map { it.title })
        assertEquals(1, listed.position)
        assertEquals("OFF", listed.repeat)
        assertEquals(true, listed.hasNext)
    }

    @Test
    fun `a shuffled queue lists the song playing first and repeat shows on the last song`() {
        val queue = assertNotNull(MusicQueue.of(songs, start = "s2")).shuffle(true)
        val listed = queueToWeb(queue, ::web)
        assertEquals("Three", listed.songs.first().title)
        assertEquals(true, listed.shuffled)
        val last = queueToWeb(MusicQueue(songs, position = 2, repeat = Repeat.ALL), ::web)
        assertEquals(true, last.hasNext, "a queue that repeats always has a next song")
        assertEquals(false, queueToWeb(MusicQueue(songs, position = 2), ::web).hasNext)
    }
}
