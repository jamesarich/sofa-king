package dev.jamesrich.sofaking.ui.guide

import androidx.compose.runtime.Immutable
import dev.jamesrich.sofaking.data.GuideWindow
import dev.jamesrich.sofaking.data.Program
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Instant

/** A span of one guide row, in whole minutes from the window start. [program] is null for a gap. */
@Immutable
internal data class GuideCell(val program: Program?, val startMinute: Long, val endMinute: Long) {
    val minutes: Long get() = endMinute - startMinute

    /** True when [minute] (null for "outside the window") falls inside this cell. */
    fun covers(minute: Long?): Boolean = minute != null && minute >= startMinute && minute < endMinute
}

internal object GuideTimeline {
    const val SLOT_MINUTES = GuideWindow.SLOT_MINUTES
    const val WINDOW_MINUTES = GuideWindow.WINDOW_MINUTES

    /** Floors [now] to the previous half hour on the UTC epoch grid. */
    fun windowStart(now: Instant): Instant = GuideWindow.start(now)

    fun windowEnd(windowStart: Instant): Instant = GuideWindow.end(windowStart)

    /**
     * The window to show at [now] given the [current] one: the same window while [now] is inside it, so the
     * grid never shifts under the user, and a fresh one once the clock has left it either way.
     */
    fun windowStartFor(current: Instant, now: Instant): Instant =
        if (now >= current && now < windowEnd(current)) current else windowStart(now)

    /** Whole minutes from [windowStart] to [instant], clamped to 0..[WINDOW_MINUTES]. */
    fun offsetMinutes(windowStart: Instant, instant: Instant): Long =
        (instant - windowStart).inWholeMinutes.coerceIn(0L, WINDOW_MINUTES)

    /** Index of the cell covering [minute], or -1 when none does. */
    fun cellIndexAt(cells: List<GuideCell>, minute: Long): Int =
        cells.indexOfFirst { minute >= it.startMinute && minute < it.endMinute }

    /**
     * The cell standing in for [previous] once its row's programs changed: the one covering [cursor] when
     * the cursor was inside [previous] (focus keeps it there), else the one at the previous cell's start.
     * Null when the new [cells] are empty.
     */
    fun cellAfterUpdate(cells: List<GuideCell>, previous: GuideCell, cursor: Long): GuideCell? {
        val minute = if (previous.covers(cursor)) cursor else previous.startMinute
        return cells.getOrNull(cellIndexAt(cells, minute))
    }

    /**
     * The window minutes visible in a strip scrolled by [scrollPx] and [viewportPx] wide, where
     * [pxPerMinute] is the width of one minute. Partly visible minutes at either edge count as visible.
     */
    fun visibleSpan(scrollPx: Float, viewportPx: Float, pxPerMinute: Float): Pair<Long, Long> {
        val start = floor(scrollPx / pxPerMinute).toLong().coerceIn(0L, WINDOW_MINUTES)
        val end = ceil((scrollPx + viewportPx) / pxPerMinute).toLong().coerceIn(0L, WINDOW_MINUTES)
        return start to end
    }

    /**
     * The minutes a row composes cells for while the strip is scrolled by [scrollPx] and [viewportPx] wide: the visible
     * ones and [COMPOSE_MARGIN_MINUTES] either side, widened to whole [COMPOSE_STEP_MINUTES] so a scroll recomposes
     * the rows only when it crosses a step.
     */
    fun composedSpan(scrollPx: Int, viewportPx: Int, pxPerMinute: Float): LongRange {
        val (start, end) = visibleSpan(scrollPx.toFloat(), viewportPx.toFloat(), pxPerMinute)
        val from = (start - COMPOSE_MARGIN_MINUTES).coerceAtLeast(0L) / COMPOSE_STEP_MINUTES * COMPOSE_STEP_MINUTES
        val to = (
            (end + COMPOSE_MARGIN_MINUTES + COMPOSE_STEP_MINUTES - 1) / COMPOSE_STEP_MINUTES *
                COMPOSE_STEP_MINUTES
            )
            .coerceAtMost(WINDOW_MINUTES)
        return from..to
    }

    /**
     * Indices of the [cells] a row composes for [span]: those overlapping it, one more either side so Left and Right
     * always find a neighbor to focus, and the cells covering the [pinned] minutes (a pending jump, the first focus),
     * whose focus requesters must be attached wherever the strip is. In order, without repeats.
     */
    fun composedCells(cells: List<GuideCell>, span: LongRange, pinned: List<Long>): List<Int> {
        val first = cells.indexOfFirst { it.endMinute > span.first }
        val last = cells.indexOfLast { it.startMinute < span.last }
        val around = if (first >= 0 && last >= first) {
            (first - 1).coerceAtLeast(0)..(last + 1).coerceAtMost(cells.lastIndex)
        } else {
            IntRange.EMPTY
        }
        val extra = pinned.map { cellIndexAt(cells, it) }.filter { it >= 0 && it !in around }
        return if (extra.isEmpty()) around.toList() else (around + extra).distinct().sorted()
    }

    /**
     * Covers `[windowStart, windowEnd)` with cells that tile it exactly, in order.
     *
     * Programs are taken in start order and clipped to the window. Overlap rule: the
     * earlier-starting program keeps its full time; a later one is trimmed to begin where
     * the previous cell ends and is dropped if nothing is left. Empty or inverted programs
     * are dropped. Times are compared in whole minutes, so seconds are truncated.
     */
    fun cellsFor(programs: List<Program>, windowStart: Instant, windowEnd: Instant): List<GuideCell> {
        val total = offsetMinutes(windowStart, windowEnd)
        if (total == 0L) return emptyList()

        val cells = mutableListOf<GuideCell>()
        var cursor = 0L
        for (program in programs.sortedBy { it.start }) {
            val start = max(offsetMinutes(windowStart, program.start), cursor)
            val end = min(offsetMinutes(windowStart, program.stop), total)
            if (end <= start) continue
            if (start > cursor) cells += GuideCell(null, cursor, start)
            cells += GuideCell(program, start, end)
            cursor = end
        }
        if (cursor < total) cells += GuideCell(null, cursor, total)
        return cells
    }
}

/** Minutes either side of the visible strip whose cells are composed, so a short scroll finds them ready. */
internal const val COMPOSE_MARGIN_MINUTES = 120L

/** The composed span moves in steps of this many minutes. */
internal const val COMPOSE_STEP_MINUTES = 60L
