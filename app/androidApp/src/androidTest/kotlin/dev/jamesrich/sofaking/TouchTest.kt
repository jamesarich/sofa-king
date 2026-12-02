package dev.jamesrich.sofaking

import android.content.Intent
import android.graphics.Point
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern
import kotlin.random.Random

/**
 * The phone app driven by touch in an emulator, against the fixture server (`app/scripts/fixture_server.py`), whose
 * address as the emulator reaches it and token arrive as the instrumentation arguments `sofakingServer` and
 * `sofakingToken`; without them the tests skip. Each test pairs the app through a `sofaking://pair` link, as from the
 * admin portal's QR code, and the server's admin API is the check on what the app did. These cover what only Android
 * does: picture-in-picture, the predictive back gesture and rotation.
 */
@RunWith(AndroidJUnit4::class)
class TouchTest {
    private val arguments = InstrumentationRegistry.getArguments()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private lateinit var server: FixtureServer
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun launchPaired() {
        val address = arguments.getString("sofakingServer")
        val token = arguments.getString("sofakingToken")
        assumeTrue("Needs the fixture server: pass sofakingServer and sofakingToken", address != null && token != null)
        server = FixtureServer(address!!, token!!)
        // The back gesture from the screen's edge, which three-button navigation does not have.
        device.executeShellCommand(
            "cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural",
        )
        // Seen as confirmed, as after a viewer's first "Got it": the full-screen player's first immersive moment
        // otherwise shows the system's hint, which takes input focus until it is tapped away.
        device.executeShellCommand("settings put secure immersive_mode_confirmations confirmed")
        device.setOrientationNatural()
        // The walk's random swipes can leave the notification shade pulled down, which takes input focus from whatever
        // opens under it; the next test starts with it closed.
        device.executeShellCommand("cmd statusbar collapse")
        // The emulator's virtual Wi-Fi drops now and then on a loaded runner (wpa_supplicant's CTRL-EVENT-DISCONNECTED,
        // reason 4), and every connection made while the emulator moves to its cellular network fails, the test's own
        // and the app's. The cellular network reaches the runner at the same 10.0.2.2 and stays up.
        device.executeShellCommand("svc wifi disable")
        val code = onceReachable { server.pairingCode() }
        val link = Uri.parse("sofaking://pair").buildUpon()
            .appendQueryParameter("server", address).appendQueryParameter("code", code).build()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        scenario = ActivityScenario.launch(Intent(Intent.ACTION_VIEW, link).setClass(context, MainActivity::class.java))
        // A start reopens the last channel full screen; Back leaves it for the guide.
        check(device.wait(Until.hasObject(By.res(FIRST_PAGE)), TIMEOUT_MS)) {
            "Neither the guide nor the player opened: ${onScreen()}"
        }
        if (device.hasObject(By.res(PLAYER))) device.pressBack()
        check(device.wait(Until.hasObject(By.res(GUIDE)), TIMEOUT_MS)) { "The guide did not open: ${onScreen()}" }
    }

    @After
    fun closeApp() {
        if (!::scenario.isInitialized) return
        device.setOrientationNatural()
        // Closed, the activity stops, and the app releases what it played; a walk can have left a second one open.
        scenario.close()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activities = ActivityLifecycleMonitorRegistry.getInstance()
            Stage.entries.filter {
                it != Stage.DESTROYED
            }.flatMap { activities.getActivitiesInStage(it) }.forEach { it.finish() }
        }
        eventually("the app to release its sessions once closed") { server.sessions().isEmpty() }
    }

    /**
     * Home from the player shrinks it into picture-in-picture, still playing; the launcher brings it back full
     * screen.
     */
    @Test
    fun pictureInPicture() {
        play("Sofa Sports")
        device.pressHome()
        eventually("picture-in-picture") { inPictureInPicture() }
        Thread.sleep(PLAYBACK_MS)
        check(server.watching().isNotEmpty()) { "The player stopped in picture-in-picture" }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(
                context.packageName,
            )!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        eventually("the player back full screen") { !inPictureInPicture() && device.hasObject(By.res(PLAYER)) }
        // Back goes to the window with input focus, which the player takes back a moment after picture-in-picture.
        check(within(TIMEOUT_MS) { appFocused() }) { "Input focus stayed on ${focusedWindow()}" }
        check(server.watching().size == 1) {
            "Back from picture-in-picture, the app holds ${server.watching().size} sessions"
        }
        device.pressBack()
        eventually("the guide, and the channel closed") {
            device.hasObject(By.res(GUIDE)) && server.watching().isEmpty()
        }
    }

    /**
     * In the full-screen player, with the system bars hidden, the first swipe from the edge only brings the bars back,
     * as Android does for immersive apps; a back swipe let go at the edge then leaves the player as it was, and one
     * carried through returns to the guide and closes the channel.
     */
    @Test
    fun predictiveBack() {
        play("Sofa Sports")
        val middle = device.displayHeight / 2
        val edge = Point(1, middle)
        device.swipe(edge.x, middle, device.displayWidth / 2, middle, SWIPE_STEPS)
        check(device.hasObject(By.res(PLAYER))) { "The first swipe from the edge left the player" }
        device.swipe(arrayOf(edge, Point(device.displayWidth / 3, middle), edge), SWIPE_STEPS / 2)
        Thread.sleep(SETTLE_MS)
        check(device.hasObject(By.res(PLAYER)) && server.watching().isNotEmpty()) {
            "A canceled back swipe left the player"
        }

        // The bars hide again about three seconds after a swipe brings them back, so a swipe can find them hidden and
        // only bring them back. On a loaded emulator a 30-step swipe takes a second rather than 150 ms, and the system
        // can let one go by as no gesture at all (once all three of a fixed three did). So the swipes go on until the
        // player leaves, for up to BACK_MS.
        var swipes = 0
        val deadline = System.currentTimeMillis() + BACK_MS
        while (device.hasObject(By.res(PLAYER)) && System.currentTimeMillis() < deadline) {
            device.swipe(edge.x, middle, device.displayWidth / 2, middle, SWIPE_STEPS)
            swipes++
            device.wait(Until.gone(By.res(PLAYER)), SWIPE_GAP_MS)
        }
        println("Predictive back: $swipes back swipes")
        check(device.wait(Until.hasObject(By.res(GUIDE)), TIMEOUT_MS)) {
            "$swipes back swipes in ${BACK_MS / 1_000} s did not return to the guide"
        }
        eventually("the channel to close") { server.watching().isEmpty() }
    }

    /** Turning the phone while a channel plays keeps the one session, and the player on screen. */
    @Test
    fun rotation() {
        play("Sofa Sports")
        listOf({
            device.setOrientationLeft()
        }, { device.setOrientationNatural() }, { device.setOrientationRight() }, { device.setOrientationNatural() })
            .forEach { turn ->
                turn()
                Thread.sleep(SETTLE_MS)
                check(device.hasObject(By.res(PLAYER))) { "The player left the screen when the phone turned" }
            }
        check(server.watching().size == 1) { "After turning, the app holds ${server.watching().size} sessions" }
    }

    /**
     * Random taps, swipes, back swipes, long presses, turns and trips to the Home screen, seeded so a walk replays from
     * the `sofakingWalkSeed` argument (and `sofakingWalkSteps`). A crash fails the run; the app must release what it
     * played once it closes (see [closeApp]).
     */
    @Test
    fun walkWithRandomTouches() {
        val seed = arguments.getString("sofakingWalkSeed")?.toLong() ?: System.currentTimeMillis()
        val steps = arguments.getString("sofakingWalkSteps")?.toInt() ?: WALK_STEPS
        val random = Random(seed)
        val walked = mutableListOf<String>()
        repeat(steps) {
            val touch = TOUCHES.random(random)
            walked += touch.name
            touch.act(device, random)
            device.waitForIdle(IDLE_MS)
            // A back swipe on the first screen leaves the app; the walk is of this app, not of the launcher's Google
            // feed, Chrome or the Play Store, whose loading has frozen the emulator mid-walk.
            bringAppBack()
        }
        println("Walk: seed $seed, $steps touches: ${walked.joinToString(" ")}")
        // Back in front, so the close checks what the walk left open.
        bringAppBack()
    }

    /** Opens the app again when something else is in front of it. */
    private fun bringAppBack() {
        if (device.hasObject(By.pkg(PACKAGE).depth(0))) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(
                context.packageName,
            )!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)), TIMEOUT_MS)
    }

    // A tap on what a channel airs now plays it full screen; the channel's name is not a button.
    private fun play(channel: String) {
        val now = By.desc(Pattern.compile(Pattern.quote("$channel, ") + ".*airing now.*"))
        val cell =
            checkNotNull(device.wait(Until.findObject(now), TIMEOUT_MS)) { "No $channel airing now in the guide" }
        cell.click()
        check(device.wait(Until.hasObject(By.res(PLAYER)), TIMEOUT_MS)) { "A tap on $channel did not open the player" }
        eventually("$channel to play") { server.watching().isNotEmpty() }
    }

    private fun inPictureInPicture(): Boolean {
        var pinned = false
        scenario.onActivity { pinned = it.isInPictureInPictureMode }
        return pinned
    }

    private fun focusedWindow(): String = device.executeShellCommand("dumpsys window").lineSequence().firstOrNull {
        "mCurrentFocus" in it
    }?.trim().orEmpty()

    /**
     * What is on screen when a launch finds neither the guide nor the player: a screenshot the workflow pulls from
     * [SCREENSHOTS] and the window hierarchy in the log, with the focused window and top activity as the message.
     */
    private fun onScreen(): String {
        val shot = "$SCREENSHOTS/launch-${System.currentTimeMillis()}.png"
        device.executeShellCommand("mkdir -p $SCREENSHOTS")
        device.executeShellCommand("screencap -p $shot")
        val hierarchy = ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }
        println("Window hierarchy at $shot:\n$hierarchy")
        val top = device.executeShellCommand("dumpsys activity activities").lineSequence()
            .firstOrNull { "topResumedActivity" in it }?.trim().orEmpty()
        return "${focusedWindow()}; $top; screenshot $shot"
    }

    private fun appFocused(): Boolean = "$PACKAGE/" in focusedWindow()

    /** The call's result once the fixture server answers, retried on a failed connection for up to [TIMEOUT_MS]. */
    private fun <T> onceReachable(call: () -> T): T {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (true) {
            try {
                return call()
            } catch (e: IOException) {
                if (System.currentTimeMillis() >= deadline) throw e
                Thread.sleep(POLL_MS)
            }
        }
    }

    private fun eventually(what: String, condition: () -> Boolean) {
        check(within(TIMEOUT_MS, condition)) { "Timed out waiting for $what" }
    }

    /** Whether the condition holds within the time, checked every [POLL_MS]. */
    private fun within(ms: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) return false
            Thread.sleep(POLL_MS)
        }
        return true
    }

    private class Touch(val name: String, val weight: Int, val act: (UiDevice, Random) -> Unit)

    private companion object {
        const val PACKAGE = "dev.jamesrich.sofaking"

        // PLAYER_TEST_TAG and GUIDE_TEST_TAG in the ui module, which MainActivity exposes as resource ids.
        const val PLAYER = "player"
        const val GUIDE = "guide"
        val FIRST_PAGE: Pattern = Pattern.compile("$PLAYER|$GUIDE")

        const val SCREENSHOTS = "/sdcard/Download/phone-tests"
        const val TIMEOUT_MS = 30_000L
        const val POLL_MS = 500L
        const val PLAYBACK_MS = 5_000L
        const val SETTLE_MS = 2_000L
        const val IDLE_MS = 1_000L
        const val SWIPE_STEPS = 30
        const val SWIPE_GAP_MS = 800L
        const val BACK_MS = 20_000L
        const val WALK_STEPS = 150

        private fun UiDevice.point(random: Random) =
            Point(displayWidth * (3 + random.nextInt(94)) / 100, displayHeight * (3 + random.nextInt(94)) / 100)

        private val WEIGHTED = listOf(
            Touch("tap", 12) { device, random -> device.point(random).let { device.click(it.x, it.y) } },
            Touch("swipe", 8) { device, random ->
                val from = device.point(random)
                val to = device.point(random)
                device.swipe(from.x, from.y, to.x, to.y, 10)
            },
            Touch("back", 4) { device, _ ->
                device.swipe(
                    1,
                    device.displayHeight / 2,
                    device.displayWidth / 2,
                    device.displayHeight / 2,
                    SWIPE_STEPS,
                )
            },
            Touch("longPress", 1) { device, random ->
                device.point(random).let { device.swipe(it.x, it.y, it.x, it.y, 200) }
            },
            Touch("turn", 1) { device, random ->
                if (random.nextBoolean()) device.setOrientationLeft() else device.setOrientationNatural()
            },
            Touch("home", 1) { device, _ ->
                device.pressHome()
                device.waitForIdle(IDLE_MS)
                device.executeShellCommand("monkey -p $PACKAGE -c android.intent.category.LAUNCHER 1")
            },
        )

        /** Each touch as often as its weight says. */
        val TOUCHES: List<Touch> = WEIGHTED.flatMap { touch -> List(touch.weight) { touch } }
    }
}

/** The fixture server's admin API, as the tests check what the app did. */
private class FixtureServer(private val base: String, private val token: String) {
    /** The app's open playback sessions; the server's own (recordings) are external. */
    fun sessions(): List<JSONObject> {
        val all = JSONArray(call("/api/v1/admin/sessions"))
        return List(all.length()) { all.getJSONObject(it) }.filter { !it.optBoolean("external") }
    }

    /** The sessions a channel opened full screen, rather than a preview in the guide. */
    fun watching(): List<JSONObject> = sessions().filter { it.optString("intent") == "watch" }

    fun pairingCode(): String = JSONObject(call("/api/v1/admin/pairing-codes", "POST")).getString("code")

    private fun call(path: String, method: String = "GET"): String {
        val connection = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.setRequestProperty("Authorization", "Bearer $token")
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
