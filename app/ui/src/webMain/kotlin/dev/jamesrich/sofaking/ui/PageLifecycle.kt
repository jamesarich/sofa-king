package dev.jamesrich.sofaking.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.events.Event

/**
 * The app's lifecycle in a browser page, which opens and frees the stream: resumed while the page is visible and
 * stopped while it is hidden or being left, as [PageVisibility] decides. Compose's own page lifecycle also follows
 * focus and starts a page that loads hidden, so a hidden page could open a session; this one reads visibility only.
 */
internal class PageLifecycle : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    private val visibility = PageVisibility(pageVisible())
    private val scope = MainScope()
    private var settling: Job? = null

    init {
        registry.currentState = if (visibility.started) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
        document.addEventListener("visibilitychange", { _: Event -> if (pageVisible()) shown() else hidden() })
        window.addEventListener("pagehide", { _: Event -> hidden() })
        window.addEventListener("pageshow", { _: Event -> if (pageVisible()) shown() })
    }

    private fun shown() {
        val dueMs = visibility.shown(uptimeMs()) ?: return
        settling?.cancel()
        settling = scope.launch {
            delay(dueMs - uptimeMs())
            if (visibility.settle(uptimeMs())) registry.currentState = Lifecycle.State.RESUMED
        }
    }

    private fun hidden() {
        settling?.cancel()
        if (visibility.hidden()) registry.currentState = Lifecycle.State.CREATED
    }
}
