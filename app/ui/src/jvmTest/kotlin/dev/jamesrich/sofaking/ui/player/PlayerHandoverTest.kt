package dev.jamesrich.sofaking.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jamesrich.sofaking.contract.OpenPlayback
import dev.jamesrich.sofaking.contract.PlaybackDescriptor
import dev.jamesrich.sofaking.contract.PlaybackSession
import dev.jamesrich.sofaking.data.Channel
import dev.jamesrich.sofaking.data.Lineup
import dev.jamesrich.sofaking.data.PlaybackSessions
import dev.jamesrich.sofaking.data.SofaKingApi
import dev.jamesrich.sofaking.ui.theme.SofaKingTheme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * The live player while another page takes its place: multiview releases the player's session as it opens, a frame
 * or more before the player's page closes, and nothing the covered player tunes in those frames may hold a session.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerHandoverTest {
    /** A server that opens, renews and releases live sessions, and keeps the ids of those still open. */
    private class Server {
        val open: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        val opened = AtomicInteger()
        private val json = Json { ignoreUnknownKeys = true }

        val engine = MockEngine { request ->
            val path = request.url.encodedPath.substringAfter("/api/v1/")
            when {
                request.method == HttpMethod.Delete -> {
                    open -= path.substringAfterLast('/')
                    respond("", HttpStatusCode.NoContent)
                }

                path == "playback-sessions" -> {
                    val channel = json.decodeFromString<OpenPlayback>(request.text()).channelId
                    val id = UUID.randomUUID().toString()
                    open += id
                    opened.incrementAndGet()
                    respond(session(id, channel), HttpStatusCode.Created, JSON_HEADERS)
                }

                path.substringAfterLast('/') in open ->
                    respond(session(path.substringAfterLast('/'), CHANNEL), HttpStatusCode.OK, JSON_HEADERS)

                else -> respond("""{"code":"SESSION_EXPIRED","message":"gone"}""", HttpStatusCode.Gone, JSON_HEADERS)
            }
        }

        private fun session(id: String, channel: String) = json.encodeToString(
            PlaybackSession(
                id = id,
                channelId = channel,
                intent = "watch",
                expiresAt = (Clock.System.now() + 45.minutes).toString(),
                descriptor = PlaybackDescriptor(
                    "hls",
                    "application/vnd.apple.mpegurl",
                    "/media/sessions/$id/1/x.m3u8",
                    1,
                ),
            ),
        )

        private fun HttpRequestData.text() = (body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
    }

    private val lineup = Lineup(
        channels = listOf(Channel(CHANNEL, 2.0, "Channel 2", null, listOf("News"))),
        guide = emptyMap(),
    )

    /**
     * The player on [server], failing every stream as a player without its engine does, so it reconnects with
     * backoff the whole time; [shown] says whether its page is on top.
     */
    private fun ComposeUiTest.showPlayer(server: Server, shown: () -> Boolean): PlaybackSessions {
        val sessions = PlaybackSessions().also {
            runBlocking { it.configure(SofaKingApi("http://server.test:8080", "token", server.engine)) }
        }
        setContent {
            SofaKingTheme {
                PlayerScreen(
                    lineup = lineup,
                    startIndex = 0,
                    player = UnavailableLivePlayer(CaptionSync(), "TEST"),
                    sessions = sessions,
                    onExit = {},
                    onChannelChange = {},
                    shown = shown(),
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) { server.opened.get() == 1 }
        return sessions
    }

    /** Runs the clock on past several reconnect waits, a frame's worth of work at a time. */
    private fun ComposeUiTest.passReconnects() {
        repeat(RECONNECT_STEPS) {
            mainClock.advanceTimeBy(STEP_MS)
            waitForIdle()
        }
    }

    @Test
    fun `a covered player opens nothing after the page coming in released its session`() =
        runSkikoComposeUiTest(Size(1920f, 1080f), Density(2f)) {
            val server = Server()
            var shown by mutableStateOf(true)
            val sessions = showPlayer(server) { shown }
            // Multiview pushed: the player's page is covered, and multiview releases the session as it opens.
            shown = false
            waitForIdle()
            runBlocking { sessions.release(forget = true) }
            passReconnects()
            assertEquals(emptySet(), server.open.toSet(), "the covered player held a session after the release")
            assertEquals(1, server.opened.get(), "the covered player tuned again")
        }

    @Test
    fun `a player shown again tunes its channel once more and holds one session`() =
        runSkikoComposeUiTest(Size(1920f, 1080f), Density(2f)) {
            val server = Server()
            var shown by mutableStateOf(true)
            val sessions = showPlayer(server) { shown }
            shown = false
            waitForIdle()
            runBlocking { sessions.release(forget = true) }
            // Back on top before its page closed, as when the page coming in is left at once.
            shown = true
            waitUntil(timeoutMillis = 5_000) {
                mainClock.advanceTimeBy(STEP_MS)
                server.open.size == 1
            }
            passReconnects()
            assertEquals(1, server.open.size, "the player holds one session")
        }

    private companion object {
        const val CHANNEL = "ch2"
        const val STEP_MS = 500L
        const val RECONNECT_STEPS = 60
        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
