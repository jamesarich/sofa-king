package dev.jamesrich.sofaking.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageVisibilityTest {
    @Test
    fun `a page that opens visible starts at once`() {
        assertTrue(PageVisibility(visible = true).started)
    }

    @Test
    fun `a page that opens hidden waits to be shown`() {
        val page = PageVisibility(visible = false)

        assertFalse(page.started)
        assertFalse(page.settle(nowMs = 5_000))
    }

    @Test
    fun `hiding a started page stops it at once`() {
        val page = PageVisibility(visible = true)

        assertTrue(page.hidden())
        assertFalse(page.started)
        assertFalse(page.hidden())
    }

    @Test
    fun `a shown page starts once it stays visible for the settle time`() {
        val page = PageVisibility(visible = false, settleMs = 1_000)

        assertEquals(1_100L, page.shown(nowMs = 100))
        assertFalse(page.settle(nowMs = 900))
        assertTrue(page.settle(nowMs = 1_100))
        assertTrue(page.started)
    }

    @Test
    fun `a blip of visibility never starts the page`() {
        val page = PageVisibility(visible = false, settleMs = 1_000)

        page.shown(nowMs = 0)
        assertFalse(page.hidden())
        assertFalse(page.settle(nowMs = 1_000))
        assertFalse(page.started)
    }

    @Test
    fun `an earlier blip's timer does not cut a later showing short`() {
        val page = PageVisibility(visible = false, settleMs = 1_000)

        page.shown(nowMs = 0)
        page.hidden()
        assertEquals(1_800L, page.shown(nowMs = 800))
        assertFalse(page.settle(nowMs = 1_000))
        assertTrue(page.settle(nowMs = 1_800))
    }

    @Test
    fun `showing a page already shown or started asks for no timer`() {
        val page = PageVisibility(visible = false)

        page.shown(nowMs = 0)
        assertNull(page.shown(nowMs = 10))
        assertNull(PageVisibility(visible = true).shown(nowMs = 0))
    }
}
