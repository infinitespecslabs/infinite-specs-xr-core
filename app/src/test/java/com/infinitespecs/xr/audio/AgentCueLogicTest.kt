package com.infinitespecs.xr.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCueLogicTest {

    @Test
    fun `only needs-input, finished and error make a sound`() {
        assertEquals(AgentCue.NEEDS_INPUT, AgentCueLogic.cueFor("AWAITING_INPUT", listOf("Yes", "No")))
        assertEquals(AgentCue.FINISHED, AgentCueLogic.cueFor("SUCCESS", emptyList()))
        assertEquals(AgentCue.ERROR, AgentCueLogic.cueFor("FAILURE", emptyList()))

        assertNull(AgentCueLogic.cueFor("AWAITING_INPUT", emptyList()))
        assertNull(AgentCueLogic.cueFor("THINKING", emptyList()))
        assertNull(AgentCueLogic.cueFor("EXECUTING", emptyList()))
        assertNull(AgentCueLogic.cueFor("IDLE", emptyList()))
    }

    @Test
    fun `cues stay quiet while a fresh connection replays history`() {
        val gate = AgentCueLogic.Gate(replayQuietMs = 2_000, minIntervalMs = 1_500)
        gate.onConnected(nowMs = 10_000)
        assertFalse(gate.tryAcquire(nowMs = 10_500))
        assertFalse(gate.tryAcquire(nowMs = 11_999))
        assertTrue(gate.tryAcquire(nowMs = 12_000))
    }

    @Test
    fun `cues are spaced apart, and a suppressed cue does not reset the spacing`() {
        val gate = AgentCueLogic.Gate(replayQuietMs = 2_000, minIntervalMs = 1_500)
        assertTrue(gate.tryAcquire(nowMs = 0))
        assertFalse(gate.tryAcquire(nowMs = 1_000))
        assertTrue(gate.tryAcquire(nowMs = 1_500))
    }
}
