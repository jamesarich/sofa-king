package dev.jamesrich.sofaking.ui

/** How long a page must stay visible before it counts as shown again. */
internal const val PAGE_SETTLE_MS = 1_000L

/**
 * Decides when a browser page counts as in the foreground, the state that opens a stream: only while it is visible,
 * and after a hide only once it has stayed visible for [settleMs]. A hidden page can be shown for a few milliseconds
 * at a time (a host that redraws a covered pane), which must not open a session and release it again. Focus plays no
 * part: a page someone watches beside another window has none. Used from the main thread.
 */
internal class PageVisibility(visible: Boolean, private val settleMs: Long = PAGE_SETTLE_MS) {
    /** True while the page counts as in the foreground. A page that opens visible counts at once. */
    var started = visible
        private set
    private var shownAtMs: Long? = null

    /** The page became visible at [nowMs]. Returns when to call [settle], or null when there is nothing to wait for. */
    fun shown(nowMs: Long): Long? {
        if (started || shownAtMs != null) return null
        shownAtMs = nowMs
        return nowMs + settleMs
    }

    /** The page was hidden or left. Returns true when it had counted as started, so the caller stops. */
    fun hidden(): Boolean {
        shownAtMs = null
        val was = started
        started = false
        return was
    }

    /** Returns true when the page has been visible since [shown] for [settleMs] at [nowMs], so the caller starts. */
    fun settle(nowMs: Long): Boolean {
        val shownAt = shownAtMs ?: return false
        if (nowMs - shownAt < settleMs) return false
        shownAtMs = null
        started = true
        return true
    }
}
