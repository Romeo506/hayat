package com.romeo.hayat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTest {

    @Test
    fun parsesPlanFromAiReply() {
        val plan = Agent.parsePlan("Ye lijiye:\n[\"reminder 5 minute chai\", \"kamai total\"]")
        assertNotNull(plan)
        assertEquals(listOf("reminder 5 minute chai", "kamai total"), plan)
    }

    @Test
    fun noListMeansNoPlan() {
        assertNull(Agent.parsePlan("Maaf kijiye, ye nahi ho sakta"))
        assertEquals(emptyList<String>(), Agent.parsePlan("[]"))
    }

    @Test
    fun onlySafeCommandsAreAllowed() {
        assertTrue(Agent.isAllowed("reminder 5 minute chai"))
        assertTrue(Agent.isAllowed("kamai total"))
        assertTrue(Agent.isAllowed("open camera"))
        assertTrue(Agent.isAllowed("yaad rakho mujhe chai pasand hai"))
        assertFalse(Agent.isAllowed("call Ali"))
        assertFalse(Agent.isAllowed("emergency"))
        assertFalse(Agent.isAllowed("whatsapp Ali salam"))
        assertFalse(Agent.isAllowed("sab bhool jao"))
        assertFalse(Agent.isAllowed("kamai delete 3"))
    }
}
