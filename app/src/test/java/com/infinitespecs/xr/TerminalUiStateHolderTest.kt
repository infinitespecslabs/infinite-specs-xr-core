package com.infinitespecs.xr

import com.infinitespecs.xr.bridge.McpSpecificationBridge.AgentStatePayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TerminalUiStateHolderTest {

    private fun TerminalUiStateHolder.texts() = transcript.value.map { it.text }

    @Test
    fun `the transcript keeps only the most recent entries`() {
        val ui = TerminalUiStateHolder(maxTranscriptEntries = 3)
        (1..5).forEach { ui.appendLog("line $it") }
        assertEquals(listOf("line 3", "line 4", "line 5"), ui.texts())
    }

    @Test
    fun `streamed fragments accumulate into one agent message`() {
        val ui = TerminalUiStateHolder()
        listOf("The repo", " has", " three\nparts.").forEach { ui.appendAgentText(it) }
        assertEquals(listOf(TranscriptEntry.Agent("The repo has three\nparts.", open = true)), ui.transcript.value)
    }

    @Test
    fun `a note or a closed block starts a new agent message`() {
        val ui = TerminalUiStateHolder()
        ui.appendAgentText("Looking.")
        ui.appendLog("> Running Tool: Bash")
        ui.appendAgentText("Found it.")
        ui.endAgentText()
        ui.appendAgentText("Next block.")

        assertEquals(
            listOf(
                TranscriptEntry.Agent("Looking."),
                TranscriptEntry.Note("> Running Tool: Bash"),
                TranscriptEntry.Agent("Found it."),
                TranscriptEntry.Agent("Next block.", open = true),
            ),
            ui.transcript.value,
        )
    }

    @Test
    fun `a successful result does not repeat the reply that was just streamed`() {
        val ui = TerminalUiStateHolder()
        ui.appendUserPrompt("tell me about this repo")
        ui.appendAgentText("It is a ")
        ui.appendAgentText("teaching project.")
        ui.appendResult(success = true, text = "It is a teaching project.\n")

        assertEquals(
            listOf(TranscriptEntry.User("tell me about this repo"), TranscriptEntry.Agent("It is a teaching project.")),
            ui.transcript.value,
        )
    }

    @Test
    fun `a result that was never streamed is shown, and a failure is a note`() {
        val ui = TerminalUiStateHolder()
        ui.appendResult(success = true, text = "Replayed answer")
        ui.appendResult(success = false, text = "Interrupted by user")
        ui.appendResult(success = true, text = "")

        assertEquals(
            listOf(TranscriptEntry.Agent("Replayed answer"), TranscriptEntry.Note("Failed: Interrupted by user")),
            ui.transcript.value,
        )
    }

    @Test
    fun `a permission payload exposes the pending choice`() {
        val ui = TerminalUiStateHolder()
        ui.applyAgentPayload(
            AgentStatePayload(state = "AWAITING_INPUT", prompt = "Run curl?", options = listOf("Yes", "No"), detail = "curl x"),
        )
        assertEquals("AWAITING_INPUT", ui.agentState.value)
        assertEquals("Run curl?", ui.inputPrompt.value)
        assertEquals(listOf("Yes", "No"), ui.inputOptions.value)
        assertEquals("curl x", ui.inputDetail.value)
    }

    @Test
    fun `a later status payload clears the answered choice`() {
        val ui = TerminalUiStateHolder()
        ui.applyAgentPayload(AgentStatePayload(state = "AWAITING_INPUT", prompt = "Run curl?", options = listOf("Yes", "No")))
        ui.applyAgentPayload(AgentStatePayload(state = "THINKING"))
        assertEquals("", ui.inputPrompt.value)
        assertEquals(emptyList<String>(), ui.inputOptions.value)
    }

    @Test
    fun `tool activity is tracked while executing and cleared when idle`() {
        val ui = TerminalUiStateHolder()
        ui.applyAgentPayload(AgentStatePayload(state = "EXECUTING", log = "Running Bash"))
        assertEquals("Running Bash", ui.activity.value)
        assertEquals(emptyList<TranscriptEntry>(), ui.transcript.value)

        ui.applyAgentPayload(AgentStatePayload(state = "THINKING"))
        assertEquals("Running Bash", ui.activity.value)

        ui.applyAgentPayload(AgentStatePayload(state = "IDLE"))
        assertEquals("", ui.activity.value)
    }

    @Test
    fun `results raise a notice that outlives the idle status that follows`() {
        val ui = TerminalUiStateHolder()
        ui.applyAgentPayload(AgentStatePayload(state = "FAILURE", log = "Session complete."))
        ui.applyAgentPayload(AgentStatePayload(state = "IDLE"))
        assertEquals(HudNotice("FAILED", isError = true), ui.notice.value)

        ui.applyAgentPayload(AgentStatePayload(state = "SUCCESS"))
        assertEquals(HudNotice("DONE"), ui.notice.value)
    }

    @Test
    fun `clearing a stale notice leaves a newer one in place`() {
        val ui = TerminalUiStateHolder()
        ui.showNotice("first")
        val first = ui.notice.value!!
        ui.showNotice("second")

        ui.clearNotice(first)
        assertEquals(HudNotice("second"), ui.notice.value)

        ui.clearNotice(HudNotice("second"))
        assertNull(ui.notice.value)
    }

    @Test
    fun `view mode toggles between the full panel and the glance HUD`() {
        val ui = TerminalUiStateHolder()
        assertEquals(TerminalUiStateHolder.VIEW_MODE_SPACE, ui.viewMode.value)
        ui.toggleViewMode()
        assertEquals(TerminalUiStateHolder.VIEW_MODE_HUD, ui.viewMode.value)
        ui.toggleViewMode()
        assertEquals(TerminalUiStateHolder.VIEW_MODE_SPACE, ui.viewMode.value)
    }
}
