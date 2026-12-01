package dev.jamesrich.sofaking.backend.catalog

import dev.jamesrich.sofaking.backend.api.GuideStatus
import dev.jamesrich.sofaking.backend.hash
import dev.jamesrich.sofaking.backend.health.HealthState
import dev.jamesrich.sofaking.backend.health.HealthStatus
import dev.jamesrich.sofaking.backend.store.BackendStore
import dev.jamesrich.sofaking.backend.store.allHealth
import dev.jamesrich.sofaking.backend.store.healthVersion
import dev.jamesrich.sofaking.contract.Catalog
import dev.jamesrich.sofaking.contract.Channel
import dev.jamesrich.sofaking.contract.ChannelGuide
import dev.jamesrich.sofaking.contract.GuideQuery
import dev.jamesrich.sofaking.contract.GuideWindow
import dev.jamesrich.sofaking.contract.Program
import dev.jamesrich.sofaking.contract.Wire
import io.ktor.http.HttpStatusCode
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** The app-facing view: lineup entries resolved against feed sources, guide programs and source health. */
class CatalogService(
    val feeds: FeedService,
    val guides: GuideService,
    val lineup: LineupService,
    private val store: BackendStore,
    private val clock: Clock,
) {
    /**
     * Lineup, feeds, guide coverage, health version and which guides are still current: everything the body depends on.
     */
    suspend fun catalogRevision(): String {
        val now = clock.instant()
        val coverage = guides.coverage
        val current = buildString {
            for (entry in lineup.entries()) {
                val end = entry.guide?.let { coverage[it.guideId]?.get(it.channelId) }
                append(entry.id).append(':').append(
                    end?.let {
                        if (it > now) {
                            "available"
                        } else {
                            "stale"
                        }
                    } ?: "none",
                ).append(',')
            }
        }
        return hash(
            "${lineup.revision()}:${feeds.published.revision()}:${guides.revision()}:${store.healthVersion()}:${hash(
                current,
            )}",
        )
    }

    suspend fun catalog(revision: String? = null): Catalog {
        val stamped = revision ?: catalogRevision()
        val states = store.allHealth()
        val coverage = guides.coverage
        val now = clock.instant()
        val channels = lineup.entries().filter { it.enabled }.map { entry -> channel(entry, states, coverage, now) }
        return Catalog(stamped, channels)
    }

    private fun channel(
        entry: LineupEntryRecord,
        states: Map<String, HealthState>,
        coverage: Map<String, Map<String, Instant>>,
        now: Instant,
    ): Channel {
        val offerings = entry.offeringIds.mapNotNull(feeds.published::offering)
        val end = entry.guide?.let { coverage[it.guideId]?.get(it.channelId) }
        return Channel(
            id = entry.id,
            displayNumber = entry.number,
            name = entry.name,
            logo = logoSource(entry),
            tags = listOfNotNull(entry.group),
            legacyGuideId = entry.guide?.channelId,
            guideStatus = when {
                entry.guide == null -> Wire.GuideStatus.UNASSIGNED
                end == null -> Wire.GuideStatus.EMPTY
                end > now -> Wire.GuideStatus.AVAILABLE
                else -> Wire.GuideStatus.STALE
            },
            playbackEligible = offerings.any { states[it.id]?.let(::eligible) == true },
        )
    }

    /**
     * The logo URL a channel shows: the entry's own, else the first of its sources' feed logos, else the mapped guide
     * channel's icon.
     */
    fun logoSource(entry: LineupEntryRecord): String? = entry.logo
        ?: entry.offeringIds.asSequence().mapNotNull(feeds.published::offering).mapNotNull {
            feeds.published.channel(it.channelId)?.logo
        }.firstOrNull()
        ?: entry.guide?.let { guides.channel(it.guideId, it.channelId)?.icon }

    /** The entry's sources in failover order; the session manager ranks them by health. */
    fun offeringsFor(channelId: String): List<Offering>? =
        lineup.entry(channelId)?.takeIf { it.enabled }?.offeringIds?.mapNotNull(feeds.published::offering)

    fun offering(id: String): Offering? = feeds.published.offering(id)

    suspend fun guide(query: GuideQuery): GuideWindow {
        if (query.channelIds.size !in 1..Wire.GUIDE_MAX_CHANNELS ||
            query.channelIds.distinct().size != query.channelIds.size
        ) {
            throw ApiFailure(
                HttpStatusCode.BadRequest,
                "INVALID_QUERY",
                "Request 1 to ${Wire.GUIDE_MAX_CHANNELS} distinct channel IDs",
            )
        }
        val from = timestamp(query.from, "from")
        val to = timestamp(query.to, "to")
        if (to <= from || Duration.between(from, to) > Duration.ofHours(Wire.GUIDE_MAX_HOURS.toLong())) {
            throw ApiFailure(
                HttpStatusCode.BadRequest,
                "INVALID_QUERY",
                "Guide window must be positive and at most ${Wire.GUIDE_MAX_HOURS} hours",
            )
        }
        // A client's catalog can name an entry removed or disabled since; it gets a removed row, not a failed query.
        val requested = query.channelIds.map { id -> id to lineup.entry(id)?.takeIf { it.enabled } }
        val revision = hash("${guides.revision()}:${lineup.revision()}")
        if (query.revision != null && query.revision != revision) {
            throw ApiFailure(HttpStatusCode.Conflict, Wire.ErrorCode.RESYNC_REQUIRED, "Guide revision changed", true)
        }
        val entries = requested.mapNotNull { it.second }
        val mapped = entries.mapNotNull { entry -> entry.guide?.let { entry to it } }
        val programs = HashMap<String, List<GuideProgram>>()
        for ((guideId, group) in mapped.groupBy { it.second.guideId }) {
            val rows = guides.programs(guideId, group.map { it.second.channelId }, from, to)
            for ((entry, mapping) in group) programs[entry.id] = rows[mapping.channelId].orEmpty()
        }
        return GuideWindow(
            revision,
            from.toString(),
            to.toString(),
            requested.map { (id, entry) ->
                if (entry == null) {
                    ChannelGuide(id, Wire.GuideStatus.REMOVED, emptyList())
                } else {
                    channelGuide(entry, programs[entry.id].orEmpty())
                }
            },
        )
    }

    private fun timestamp(value: String, field: String): Instant = try {
        Instant.parse(value)
    } catch (_: Exception) {
        throw ApiFailure(HttpStatusCode.BadRequest, "INVALID_QUERY", "Invalid $field timestamp")
    }

    private fun channelGuide(entry: LineupEntryRecord, programs: List<GuideProgram>): ChannelGuide {
        val rows = programs.map { it.toWire(entry.id) }
        val status = when {
            entry.guide == null -> Wire.GuideStatus.UNASSIGNED
            rows.isEmpty() -> Wire.GuideStatus.EMPTY
            else -> Wire.GuideStatus.AVAILABLE
        }
        return ChannelGuide(entry.id, status, rows)
    }
}

/** The program as the app reads it, on the lineup entry [entryId]. */
internal fun GuideProgram.toWire(entryId: String): Program {
    val start = startsAt.toString()
    val end = endsAt.toString()
    return Program(
        stableId("programme:$entryId:$start:$end:$title"),
        entryId, start, end, title, description,
        subTitle,
        episodeLabel(episodeNumbers),
        isNew, rating?.value, icon,
        categories.map(String::trim).filter(String::isNotEmpty).distinct(),
    )
}

/** The counts from 0 an `xmltv_ns` episode number may hold. */
private val XMLTV_NS_NUMBERS = 0..99_999

private val ONSCREEN_SEASON_EPISODE = Regex("""[Ss](\d{1,4})\s*[Ee](\d{1,5})""")

/** One-based season and episode numbers; either may be unknown. */
data class SeasonEpisode(val season: Int?, val episode: Int?)

/**
 * The season and episode a program's numbering names: from a zero-based `xmltv_ns` value first, then an
 * `S02E05`-style `onscreen` one; null when neither names a number.
 */
fun seasonEpisode(numbers: List<EpisodeNumber>): SeasonEpisode? = xmltvNsSeasonEpisode(numbers)
    ?: onscreenSeasonEpisode(numbers)

private fun xmltvNsSeasonEpisode(numbers: List<EpisodeNumber>): SeasonEpisode? {
    val parts = numbers.firstOrNull { it.system == "xmltv_ns" }?.value?.split('.') ?: return null
    fun part(index: Int) = parts.getOrNull(index)?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf {
        it in XMLTV_NS_NUMBERS
    }?.plus(1)
    return SeasonEpisode(part(0), part(1)).takeIf { it.season != null || it.episode != null }
}

private fun onscreenSeasonEpisode(numbers: List<EpisodeNumber>): SeasonEpisode? {
    val onscreen = numbers.firstOrNull { it.system == "onscreen" }?.value ?: return null
    return ONSCREEN_SEASON_EPISODE.matchEntire(onscreen.trim())?.let { match ->
        SeasonEpisode(match.groupValues[1].toInt(), match.groupValues[2].toInt())
    }
}

/**
 * A display label for a program's numbering: `S2 E5` from a zero-based `xmltv_ns` value or an `S02E05`-style
 * `onscreen` one, `E5` or `S2` when the source numbers only one, else the `onscreen` text itself.
 */
fun episodeLabel(numbers: List<EpisodeNumber>): String? {
    seasonEpisode(numbers)?.let { (season, episode) ->
        return listOfNotNull(season?.let { "S$it" }, episode?.let { "E$it" }).joinToString(" ")
    }
    return numbers.firstOrNull { it.system == "onscreen" }?.value?.take(NUMBER_LIMIT)
}

fun eligible(state: HealthState): Boolean = !state.manuallyDisabled &&
    state.status in setOf(HealthStatus.UNVERIFIED, HealthStatus.HEALTHY, HealthStatus.SUSPECT)
