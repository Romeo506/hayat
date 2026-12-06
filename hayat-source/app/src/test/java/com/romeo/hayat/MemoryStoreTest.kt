package com.romeo.hayat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryStoreTest {

    @Test
    fun refusesPasswordsAndKeys() {
        assertTrue(MemoryStore.looksSensitive("mera password 12345 hai"))
        assertTrue(MemoryStore.looksSensitive("my API key is abc"))
        assertTrue(MemoryStore.looksSensitive("OTP 4821"))
        assertTrue(MemoryStore.looksSensitive("card 4111111111111111"))
        assertTrue(MemoryStore.looksSensitive("gsk_abcdef"))
    }

    @Test
    fun allowsNormalFacts() {
        assertFalse(MemoryStore.looksSensitive("meri behan ka naam Ayesha hai"))
        assertFalse(MemoryStore.looksSensitive("mujhe chai pasand hai"))
        assertFalse(MemoryStore.looksSensitive("task complete karna hai"))
    }
}
