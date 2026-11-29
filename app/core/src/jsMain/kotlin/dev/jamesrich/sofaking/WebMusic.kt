package dev.jamesrich.sofaking

import dev.jamesrich.sofaking.data.ItemKind
import dev.jamesrich.sofaking.data.MediaItem
import dev.jamesrich.sofaking.data.MediaItemDetail
import dev.jamesrich.sofaking.data.MusicQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.promise
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.js.Promise
import kotlin.time.Duration.Companion.seconds

/**
 * The songs the page's player plays one after another, as the apps' Now playing does: a song plays on through its
 * album, and an album or an artist's page can start them shuffled. The queue is the shared [MusicQueue], so next,
 * previous, shuffle and repeat behave as they do everywhere else.
 */
@JsExport
class WebMusic internal constructor(private val parts: WebParts) {
    private val library = parts.library
    private var queue: MusicQueue? = null

    /**
     * Starts a queue from [itemId]: a song plays on through the songs of its album, from it; an album, or any other
     * page with songs under it, plays them from the first. [shuffled] plays them in a random order, a song first.
     * Null when there is nothing to play.
     */
    fun start(itemId: String, shuffled: Boolean): Promise<WebQueue?> = parts.scope.promise {
        val detail = detailOf(itemId) ?: return@promise null
        val item = detail.item
        val songs = if (item.kind == ItemKind.TRACK) {
            item.parentId?.let { detailOf(it)?.children }?.takeIf { list -> list.any { it.id == item.id } }
                ?: listOf(item)
        } else {
            detail.children
        }
        queue = MusicQueue.of(songs, start = item.id.takeIf { item.kind == ItemKind.TRACK }, shuffled = shuffled)
        current()
    }

    /** The queue as it stands, or null when none is playing. */
    fun current(): WebQueue? = queue?.let { queueToWeb(it) { song -> parts.toWeb(song) } }

    /** The queue playing [itemId] now; null when the queue plays something else, or there is none. */
    fun playing(itemId: String): WebQueue? = current()?.takeIf { it.songs[it.position].id == itemId }

    /** On to the next song, [ended] when the one before ran to its end; null when the queue has played out. */
    fun next(ended: Boolean): WebQueue? = move { it.next(ended) }

    fun previous(): WebQueue? = move { it.previous() }

    /** The song at [index] in the queue's order, picked in its list. */
    fun at(index: Int): WebQueue? = move { it.at(index) }

    fun shuffle(on: Boolean): WebQueue? = move { it.shuffle(on) }

    /** Off, then the whole queue, then the one song, then off again. */
    fun nextRepeat(): WebQueue? = move { it.nextRepeat() }

    /** The viewer left the player: the queue stops. */
    fun clear() {
        queue = null
    }

    private fun move(step: (MusicQueue) -> MusicQueue?): WebQueue? {
        val moved = queue?.let(step) ?: return null
        queue = moved
        return current()
    }

    private suspend fun detailOf(itemId: String): MediaItemDetail? = withTimeoutOrNull(DETAIL_WAIT) {
        library.openItem(itemId).use { page -> page.state.first { it !is ItemDetailState.Loading } }
    }.let { (it as? ItemDetailState.Ready)?.detail }
}

/** A music queue as the page lists it: its [songs] in the order they play, the one at [position] playing now. */
@JsExport
class WebQueue(
    val songs: Array<WebItem>,
    val position: Int,
    /** `OFF`, `ALL` or `ONE`. */
    val repeat: String,
    val shuffled: Boolean,
    /** True when the song playing now has another after it, counting a queue that repeats. */
    val hasNext: Boolean,
)

internal fun queueToWeb(queue: MusicQueue, item: (MediaItem) -> WebItem): WebQueue = WebQueue(
    songs = queue.order.map { item(queue.songs[it]) }.toTypedArray(),
    position = queue.position,
    repeat = queue.repeat.name,
    shuffled = queue.shuffled,
    hasNext = queue.hasNext,
)

/** How long the player waits for an album's songs before it plays the one song alone. */
private val DETAIL_WAIT = 5.seconds
