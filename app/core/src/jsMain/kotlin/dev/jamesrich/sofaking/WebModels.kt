package dev.jamesrich.sofaking

import dev.jamesrich.sofaking.data.AppSettings
import dev.jamesrich.sofaking.data.Channel
import dev.jamesrich.sofaking.data.MediaItem
import dev.jamesrich.sofaking.data.MediaItemDetail
import dev.jamesrich.sofaking.data.MediaShelf
import dev.jamesrich.sofaking.data.PlaybackStream
import dev.jamesrich.sofaking.data.Program
import dev.jamesrich.sofaking.data.ServerCapabilities
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

// The flat values TypeScript reads: strings, booleans, `Int`s and `Double`s (milliseconds since the epoch, since
// `Long` does not cross), arrays for lists, and `null` for absent.

@JsExport
class WebProgram(
    val title: String,
    val subTitle: String?,
    val episode: String?,
    val description: String?,
    val startMs: Double,
    val stopMs: Double,
    val isNew: Boolean,
    val rating: String?,
    val icon: String?,
)

/** A channel with the programs from the one on now to six hours ahead, in order. */
@JsExport
class WebChannel(
    val id: String,
    val number: Double,
    val name: String,
    val logo: String?,
    val groups: Array<String>,
    val programs: Array<WebProgram>,
)

/**
 * [state] is `loading`, `unconfigured`, `failed` or `ready`; [message] says why for `failed`, and [signedOut] is true
 * when the server turned this device's token away.
 */
@JsExport
class WebLineup(
    val state: String,
    val message: String,
    val channels: Array<WebChannel>,
    val guideLoading: Boolean,
    val signedOut: Boolean = false,
)

@JsExport
class WebSettingsState(
    val serverUrl: String,
    val tokenSet: Boolean,
    val captionsEnabled: Boolean,
    /** `PLAY`, `SCREEN_MUTED` or `SCREEN`: what the live player does in an ad break. */
    val liveBreaks: String,
    val favorites: Array<String>,
    val recentChannels: Array<String>,
    val guideFilter: String?,
    val lastChannel: String?,
    /** `AUTO`, `BUTTON` or `OFF`: how the player meets an intro, and the end credits. */
    val skipIntros: String = "BUTTON",
    val skipCredits: String = "BUTTON",
    /** Up next counts down and plays the next episode by itself; false waits for Play now. */
    val autoplayNext: Boolean = true,
)

@JsExport
class WebCapabilities(val answered: Boolean, val library: Boolean)

/** An audio or subtitle track as the player's picker lists it; a [picture] subtitle is one the server draws in. */
@JsExport
class WebTrack(val index: Int, val label: String, val picture: Boolean)

/**
 * A file's tracks, with the ones it starts with: [audioIndex] and [subtitleIndex] (null for no subtitles) are on in
 * the picker, and [openAudio] is the audio track to ask the stream for, null for the file's own.
 */
@JsExport
class WebTracks(
    val audio: Array<WebTrack>,
    val subtitles: Array<WebTrack>,
    val audioIndex: Int?,
    val openAudio: Int?,
    val subtitleIndex: Int?,
)

/**
 * The intro or credits the player is in, as this browser's skip settings meet it: [kind] is `intro` or `credits`,
 * [endMs] where skipping lands in the item, [auto] when it skips itself after a countdown, and [runsToEnd] for credits
 * that end with the item, so that skipping them means what plays next.
 */
@JsExport
class WebSkip(val kind: String, val endMs: Double, val auto: Boolean, val runsToEnd: Boolean)

/** A subtitle's text between two places in the item. */
@JsExport
class WebCue(val startMs: Double, val endMs: Double, val text: String)

@JsExport
class WebStream(
    val channelId: String,
    val sessionId: String,
    val url: String,
    val mimeType: String,
    val epoch: Int,
    val seekable: Boolean,
    val itemId: String?,
    /** `direct` for a file played as it is, else the server's HLS. */
    val mode: String,
    val offsetMs: Double,
    val startAtMs: Double,
    val itemDurationMs: Double?,
)

@JsExport
class WebItem(
    val id: String,
    val libraryId: String,
    val kind: String,
    val title: String,
    val showTitle: String?,
    val episodeLabel: String?,
    val year: Int?,
    val overview: String?,
    val durationMs: Double?,
    val poster: String?,
    val backdrop: String?,
    val playable: Boolean,
    val children: Int,
    val unwatched: Int,
    val positionMs: Double,
    val watched: Boolean,
    /** How far in, 0 to 1, or null when not started or the length is unknown. */
    val progress: Double?,
    /** True when the server found no video or audio in the file, so it cannot play. */
    val unreadable: Boolean = false,
    /**
     * For one of an item's extras, what it is: `trailer`, `featurette`, `behind_the_scenes`, `deleted_scene`,
     * `interview`, `scene`, `short` or `other`.
     */
    val extra: String? = null,
)

@JsExport
class WebShelf(val key: String, val title: String, val items: Array<WebItem>)

@JsExport
class WebLibraryInfo(val id: String, val name: String, val kind: String, val itemCount: Int)

@JsExport
class WebHome(
    val state: String,
    val message: String,
    val shelves: Array<WebShelf>,
    val libraries: Array<WebLibraryInfo>,
    /** True when [state] is `failed` because the server turned this device's token away. */
    val signedOut: Boolean = false,
    /** The item the home leads with, or null when no row offers one. */
    val spotlight: WebSpotlight? = null,
)

/**
 * The item the library home leads with, as the Compose apps choose it: the first of Continue watching or, without
 * one, of Recently added. [tagline] is the first sentence of its overview, and Play [resumes] an item in progress.
 */
@JsExport
class WebSpotlight(val item: WebItem, val tagline: String?, val resumes: Boolean)

/** The first item in title order under [letter] is at [offset] in the grid. */
@JsExport
class WebLetter(val letter: String, val offset: Int)

@JsExport
class WebGrid(
    val libraryId: String,
    val items: Array<WebItem>,
    val genres: Array<String>,
    /** Where each first letter starts, in title order; empty in any other order. */
    val letters: Array<WebLetter>,
    val total: Int,
    val hasMore: Boolean,
    val loading: Boolean,
    val error: String?,
    /** The names of the library's collections, for a filter; empty in a library with none. */
    val collections: Array<String>,
)

@JsExport
class WebItemDetail(
    val item: WebItem,
    val children: Array<WebItem>,
    val next: WebItem?,
    val tagline: String?,
    val studio: String?,
    val cast: Array<String>,
    val directors: Array<String>,
    val genres: Array<String>,
    val related: Array<WebItem>,
    /** The cast with their roles and photos, where the server knows any; empty when [cast] is all there is. */
    val people: Array<WebCastPerson>,
    /** The name of the collection a movie is part of, and the collection's other movies in release order. */
    val collection: String?,
    val collectionItems: Array<WebItem>,
    /** A movie's or show's trailers, featurettes and other extras, each with its [WebItem.extra]. */
    val extras: Array<WebItem> = emptyArray(),
    /** Each source's score as its page names it, as in "IMDb 7.8" or "Rotten Tomatoes 91%". */
    val ratings: Array<String> = emptyArray(),
)

/** One of an item's cast: the role they play and their photo's address, either of which may be missing. */
@JsExport
class WebCastPerson(val name: String, val role: String?, val photo: String?)

/**
 * [state] is `loading`, `failed` (with [message]) or `ready` (with [detail]). [listed] says whether the item is on the
 * household's watchlist, and is null for an item that cannot go on it or on a server without one.
 */
@JsExport
class WebItemState(val state: String, val message: String, val detail: WebItemDetail?, val listed: Boolean? = null)

internal fun Program.toWeb() = WebProgram(
    title,
    subTitle,
    episode,
    description,
    start.toEpochMilliseconds().toDouble(),
    stop.toEpochMilliseconds().toDouble(),
    isNew,
    rating,
    icon,
)

internal fun lineupToWeb(state: LineupState): WebLineup = when (state) {
    LineupState.Loading -> WebLineup("loading", "", emptyArray(), false)

    LineupState.Unconfigured -> WebLineup("unconfigured", "", emptyArray(), false)

    is LineupState.Failed -> WebLineup("failed", state.message, emptyArray(), false, state.signedOut)

    is LineupState.Ready -> {
        val lineup = state.visible
        val now = Clock.System.now()
        val horizon = now + PROGRAM_HORIZON
        WebLineup(
            "ready",
            "",
            lineup.channels.map { channel ->
                val programs = lineup.guide[channel.guideId].orEmpty().filter { it.stop > now && it.start < horizon }
                channel.toWeb(programs)
            }.toTypedArray(),
            lineup.guideLoading,
        )
    }
}

private val PROGRAM_HORIZON = 6.hours

internal fun Channel.toWeb(programs: List<Program>) = WebChannel(
    guideId,
    number,
    name,
    logo,
    groups.toTypedArray(),
    programs.map { it.toWeb() }.toTypedArray(),
)

internal fun AppSettings.toWeb() = WebSettingsState(
    serverUrl,
    apiToken.isNotEmpty(),
    captionsEnabled,
    liveBreaks.name,
    favorites.toTypedArray(),
    recentChannels.toTypedArray(),
    guideFilter,
    lastChannel,
    skips.intros.name,
    skips.credits.name,
    autoplayNext,
)

internal fun ServerCapabilities.toWeb() = WebCapabilities(answered, library)

internal fun PlaybackStream.toWeb() = WebStream(
    channelId,
    sessionId,
    url,
    mimeType,
    epoch,
    seekable,
    itemId,
    mode.ifEmpty { "live" },
    offsetMs.toDouble(),
    startAtMs.toDouble(),
    itemDurationMs?.toDouble(),
)

internal fun WebParts.toWeb(item: MediaItem): WebItem {
    remember(item)
    val progress = item.progress
    return WebItem(
        item.id,
        item.libraryId,
        item.kind.name.lowercase(),
        item.title,
        item.showTitle,
        item.episodeLabel,
        item.year,
        item.overview,
        item.durationMs?.toDouble(),
        item.poster,
        item.backdrop,
        item.kind.playable,
        item.children,
        item.unwatched,
        progress?.positionMs?.toDouble() ?: 0.0,
        progress?.watched == true,
        progress?.takeIf { it.inProgress && !it.watched }?.fraction?.toDouble(),
        item.unreadable,
        item.extra?.name?.lowercase(),
    )
}

internal fun WebParts.toWeb(shelf: MediaShelf) = WebShelf(shelf.key, shelf.title, shelf.items.toWeb(this))

internal fun List<MediaItem>.toWeb(parts: WebParts): Array<WebItem> = map { parts.toWeb(it) }.toTypedArray()

internal fun WebParts.toWeb(detail: MediaItemDetail) = WebItemDetail(
    toWeb(detail.item),
    detail.children.toWeb(this),
    detail.next?.let { toWeb(it) },
    detail.tagline,
    detail.studio,
    detail.cast.toTypedArray(),
    detail.directors.toTypedArray(),
    detail.item.genres.toTypedArray(),
    detail.related.toWeb(this),
    detail.people.map { WebCastPerson(it.name, it.role, it.photo) }.toTypedArray(),
    detail.collection?.name,
    detail.collection?.items.orEmpty().filter { it.id != detail.item.id }.toWeb(this),
    detail.extras.toWeb(this),
    detail.ratings.map { it.label }.toTypedArray(),
)
