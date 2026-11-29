package com.infinitespecs.xr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TerminalInteractionLogicTest {

    // ── resolveAgentInputAction ──────────────────────────────────────────────

    @Test
    fun `a pending permission request routes the option to SubmitPermission`() {
        val action = TerminalInteractionLogic.resolveAgentInputAction(
            selectedOption = "Yes",
            hasPendingPermissionRequest = true,
            hasPendingQuestionRequest = false,
        )
        assertEquals(TerminalInteractionLogic.AgentInputAction.SubmitPermission("Yes"), action)
    }

    @Test
    fun `a pending question request routes the option to SubmitQuestion`() {
        val action = TerminalInteractionLogic.resolveAgentInputAction(
            selectedOption = "Spaces",
            hasPendingPermissionRequest = false,
            hasPendingQuestionRequest = true,
        )
        assertEquals(TerminalInteractionLogic.AgentInputAction.SubmitQuestion("Spaces"), action)
    }

    @Test
    fun `neither pending request resolves to None`() {
        val action = TerminalInteractionLogic.resolveAgentInputAction(
            selectedOption = "Yes",
            hasPendingPermissionRequest = false,
            hasPendingQuestionRequest = false,
        )
        assertEquals(TerminalInteractionLogic.AgentInputAction.None, action)
    }

    @Test
    fun `a pending permission request takes precedence when both are somehow set`() {
        val action = TerminalInteractionLogic.resolveAgentInputAction(
            selectedOption = "Yes",
            hasPendingPermissionRequest = true,
            hasPendingQuestionRequest = true,
        )
        assertEquals(TerminalInteractionLogic.AgentInputAction.SubmitPermission("Yes"), action)
    }

    // ── resolveSttFallbackText ────────────────────────────────────────────────

    @Test
    fun `an error mentioning 'not available' triggers the emulator fallback`() {
        val fallback = TerminalInteractionLogic.resolveSttFallbackText("Speech recognition not available on this device")
        assertEquals("Run debug build and test stage rig left", fallback)
    }

    @Test
    fun `an error mentioning 'Client' triggers the emulator fallback`() {
        val fallback = TerminalInteractionLogic.resolveSttFallbackText("Client side error")
        assertEquals("Run debug build and test stage rig left", fallback)
    }

    @Test
    fun `the fallback match is case-insensitive`() {
        assertEquals("Run debug build and test stage rig left", TerminalInteractionLogic.resolveSttFallbackText("NOT AVAILABLE"))
        assertEquals("Run debug build and test stage rig left", TerminalInteractionLogic.resolveSttFallbackText("client error"))
    }

    @Test
    fun `an unrelated STT error does not trigger the fallback`() {
        assertNull(TerminalInteractionLogic.resolveSttFallbackText("No speech input detected"))
        assertNull(TerminalInteractionLogic.resolveSttFallbackText("Audio recording error"))
        assertNull(TerminalInteractionLogic.resolveSttFallbackText("Network error"))
    }

    @Test
    fun `an error matching both fallback substrings still returns the single fallback text`() {
        val fallback = TerminalInteractionLogic.resolveSttFallbackText("Client: recognizer not available")
        assertEquals("Run debug build and test stage rig left", fallback)
    }

    // ── resolveVoiceAction ───────────────────────────────────────────────────

    private val permissionOptions = listOf("Yes", "Yes, and always allow Bash `git push` for this project", "No")

    private fun voice(transcript: String, agentState: String = "IDLE", options: List<String> = emptyList()) = TerminalInteractionLogic.resolveVoiceAction(transcript, agentState, options)

    @Test
    fun `with nothing pending, speech becomes a prompt`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.SubmitPrompt("Run the tests"),
            voice("  Run the tests "),
        )
    }

    @Test
    fun `blank speech does nothing`() {
        assertEquals(TerminalInteractionLogic.VoiceAction.None, voice("   "))
    }

    @Test
    fun `approve and deny synonyms pick the permission options`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.SelectOption("Yes"),
            voice("Approve.", "AWAITING_INPUT", permissionOptions),
        )
        assertEquals(
            TerminalInteractionLogic.VoiceAction.SelectOption("No"),
            voice("deny", "AWAITING_INPUT", permissionOptions),
        )
    }

    @Test
    fun `always picks the generated always-allow option`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.SelectOption(permissionOptions[1]),
            voice("always allow", "AWAITING_INPUT", permissionOptions),
        )
    }

    @Test
    fun `an option can be chosen by saying its name`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.SelectOption("Spaces"),
            voice("spaces", "AWAITING_INPUT", listOf("Tabs", "Spaces")),
        )
    }

    @Test
    fun `yes does not pick an arbitrary answer to a question`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.Unmatched,
            voice("yes", "AWAITING_INPUT", listOf("Tabs", "Spaces")),
        )
    }

    @Test
    fun `unmatched speech while a choice is pending never becomes a prompt`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.Unmatched,
            voice("delete everything", "AWAITING_INPUT", permissionOptions),
        )
    }

    @Test
    fun `stop interrupts only while the agent is busy`() {
        assertEquals(TerminalInteractionLogic.VoiceAction.Interrupt, voice("Stop!", "EXECUTING"))
        assertEquals(TerminalInteractionLogic.VoiceAction.Interrupt, voice("cancel", "THINKING"))
        assertEquals(TerminalInteractionLogic.VoiceAction.SubmitPrompt("stop"), voice("stop", "IDLE"))
    }

    @Test
    fun `a longer sentence containing stop is still a prompt`() {
        assertEquals(
            TerminalInteractionLogic.VoiceAction.SubmitPrompt("stop using tabs"),
            voice("stop using tabs", "THINKING"),
        )
    }
}
