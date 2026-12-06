package com.romeo.hayat

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkTest {

    @Test
    fun formatsDurations() {
        assertEquals("1 minute se kam", Work.formatDuration(30_000L))
        assertEquals("5 minute", Work.formatDuration(5 * 60_000L))
        assertEquals("1 ghanta 5 minute", Work.formatDuration(65 * 60_000L))
        assertEquals("2 ghante", Work.formatDuration(2 * 3_600_000L))
    }
}
