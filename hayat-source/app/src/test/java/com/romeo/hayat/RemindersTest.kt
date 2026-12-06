package com.romeo.hayat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemindersTest {

    @Test
    fun parsesMinutesAndHours() {
        val a = Reminders.parseDelay("10 minute chai peeni hai")!!
        assertEquals(600_000L, a.first)
        assertEquals("chai peeni hai", a.second)

        val b = Reminders.parseDelay("2 ghante namaz")!!
        assertEquals(7_200_000L, b.first)
        assertEquals("namaz", b.second)

        val c = Reminders.parseDelay("5 min")!!
        assertEquals(300_000L, c.first)
    }

    @Test
    fun rejectsBadInput() {
        assertNull(Reminders.parseDelay("abc minute chai"))
        assertNull(Reminders.parseDelay("0 minute chai"))
        assertNull(Reminders.parseDelay("10 din chai"))
        assertNull(Reminders.parseDelay("10"))
        assertNull(Reminders.parseDelay("99999 hours x"))
    }
}
