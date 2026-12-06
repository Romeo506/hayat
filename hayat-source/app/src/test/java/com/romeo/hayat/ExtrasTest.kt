package com.romeo.hayat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtrasTest {

    @Test
    fun parsesAmounts() {
        assertEquals(5000.0, Extras.parseAmount("5000")!!, 0.0)
        assertEquals(5000.0, Extras.parseAmount("5,000")!!, 0.0)
        assertEquals(12.5, Extras.parseAmount("12.5")!!, 0.0)
        assertNull(Extras.parseAmount("abc"))
        assertNull(Extras.parseAmount(""))
    }

    @Test
    fun formatsAmounts() {
        assertEquals("Rs 5000", Extras.fmt(5000.0))
        assertEquals("Rs 12.50", Extras.fmt(12.5))
    }
}
