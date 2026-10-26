package com.example.eta.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeToActTest {

    @Test
    fun `a release at 40 percent of the row width commits the swipe`() {
        assertTrue(swipeCommits(offsetPx = 400f, widthPx = 1000f))
    }

    @Test
    fun `a release just short of 40 percent springs the row back`() {
        assertFalse(swipeCommits(offsetPx = 399f, widthPx = 1000f))
    }

    @Test
    fun `nothing commits before the row has been measured`() {
        assertFalse(swipeCommits(offsetPx = 0f, widthPx = 0f))
    }
}
