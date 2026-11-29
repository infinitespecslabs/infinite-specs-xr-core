package com.infinitespecs.xr

import com.infinitespecs.xr.bridge.McpSpecificationBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One item in the session transcript. */
sealed interface TranscriptEntry {
    val text: String

    /** A reply from the agent. [open] while it is still streaming. */
    data class Agent(override val text: String, val open: Boolean = false) : TranscriptEntry

    /** A prompt the user sent. */
    data class User(override val text: String) : TranscriptEntry

    /** A one-line system note. */
    data class Note(override val text: String) : TranscriptEntry
}

/** A short, transient message for the user (a result, a permission rationale, voice feedback). */
data class HudNotice(val text: String, val isError: Boolean = false)

/**
 * Presenter-independent UI state for a terminal session.
 *
 * Every presenter (the headset spatial panel, the glance HUD, and later the
 * wired-glasses and audio-only presenters) reads the same flows, so no device
 * class loses a capability by showing less of it. Holds no Android-framework
 * dependency, so it is unit-testable on the JVM.
 */
class TerminalUiStateHolder(private val maxTranscriptEntries: Int = DEFAULT_MAX_TRANSCRIPT_ENTRIES) {

    private val _agentState = MutableStateFlow("OFFLINE")
    val agentState: StateFlow<String> = _agentState

    private val _inputPrompt = MutableStateFlow("")
    val inputPrompt: StateFlow<String> = _inputPrompt

    private val _inputOptions = MutableStateFlow<List<String>>(emptyList())
    val inputOptions: StateFlow<List<String>> = _inputOptions

    private val _inputDetail = MutableStateFlow("")
    val inputDetail: StateFlow<String> = _inputDetail

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening

    private val _promptInput = MutableStateFlow("")
    val promptInput: StateFlow<String> = _promptInput

    private val _viewMode = MutableStateFlow(VIEW_MODE_SPACE)
    val viewMode: StateFlow<String> = _viewMode

    /** The conversation: whole messages, in order. Streamed text accumulates into one entry. */
    private val _transcript = MutableStateFlow<List<TranscriptEntry>>(emptyList())
    val transcript: StateFlow<List<TranscriptEntry>> = _transcript

    /** What the agent is doing right now (e.g. "Running Bash"); empty when it is not executing a tool. */
    private val _activity = MutableStateFlow("")
    val activity: StateFlow<String> = _activity

    private val _notice = MutableStateFlow<HudNotice?>(null)
    val notice: StateFlow<HudNotice?> = _notice

    /** Seconds left before a dictated prompt is sent; null when nothing is queued. */
    private val _pendingSendSeconds = MutableStateFlow<Int?>(null)
    val pendingSendSeconds: StateFlow<Int?> = _pendingSendSeconds

    private fun append(entry: TranscriptEntry) {
        _transcript.value = (closeOpenText(_transcript.value) + entry).takeLast(maxTranscriptEntries)
    }

    private fun closeOpenText(entries: List<TranscriptEntry>): List<TranscriptEntry> {
        val last = entries.lastOrNull()
        return if (last is TranscriptEntry.Agent && last.open) entries.dropLast(1) + last.copy(open = false) else entries
    }

    /** A one-line note: a tool run, a connection change, a permission grant. */
    fun appendLog(line: String) = append(TranscriptEntry.Note(line))

    /** Adds a streamed fragment to the agent message in progress, starting one if needed. */
    fun appendAgentText(delta: String) {
        val entries = _transcript.value
        val last = entries.lastOrNull()
        if (last is TranscriptEntry.Agent && last.open) {
            _transcript.value = entries.dropLast(1) + last.copy(text = last.text + delta)
        } else {
            append(TranscriptEntry.Agent(delta, open = true))
        }
    }

    /** Ends the agent message in progress, so the next fragment starts a new one. */
    fun endAgentText() {
        _transcript.value = closeOpenText(_transcript.value)
    }

    fun appendUserPrompt(text: String) = append(TranscriptEntry.User(text))

    /**
     * Records the end of a turn. A successful result repeats the reply that
     * was just streamed, so it is only added when it is not already the last
     * agent message (e.g. after a reconnect that replays results without
     * their fragments).
     */
    fun appendResult(success: Boolean, text: String) {
        endAgentText()
        if (text.isBlank()) return
        if (!success) {
            append(TranscriptEntry.Note("Failed: $text"))
            return
        }
        val lastReply = _transcript.value.lastOrNull { it is TranscriptEntry.Agent }?.text
        if (lastReply?.trim() != text.trim()) append(TranscriptEntry.Agent(text, open = false))
    }

    /**
     * Applies one state update from the bridge. Each payload replaces the
     * pending prompt/options/detail, so a plain status update clears a card
     * that has been answered.
     */
    fun applyAgentPayload(payload: McpSpecificationBridge.AgentStatePayload) {
        _agentState.value = payload.state
        _inputPrompt.value = payload.prompt
        _inputOptions.value = payload.options
        _inputDetail.value = payload.detail
        // A tool run is already noted by the log stream; here it only updates the activity line.
        if (payload.log.isNotEmpty() && payload.state != "EXECUTING") appendLog(payload.log)

        when (payload.state) {
            "EXECUTING" -> if (payload.log.isNotEmpty()) _activity.value = payload.log

            "SUCCESS" -> {
                _activity.value = ""
                _notice.value = HudNotice("DONE")
            }

            "FAILURE" -> {
                _activity.value = ""
                _notice.value = HudNotice("FAILED", isError = true)
            }

            "IDLE", "OFFLINE" -> _activity.value = ""
        }
    }

    fun setAgentState(state: String) {
        _agentState.value = state
        if (state == "IDLE" || state == "OFFLINE") _activity.value = ""
    }

    fun clearPendingInput() {
        _inputPrompt.value = ""
        _inputOptions.value = emptyList()
        _inputDetail.value = ""
    }

    fun setListening(listening: Boolean) {
        _isListening.value = listening
    }

    fun setPromptInput(text: String) {
        _promptInput.value = text
    }

    fun toggleViewMode() {
        _viewMode.value = if (_viewMode.value == VIEW_MODE_SPACE) VIEW_MODE_HUD else VIEW_MODE_SPACE
    }

    fun showNotice(text: String, isError: Boolean = false) {
        _notice.value = HudNotice(text, isError)
    }

    /** Clears [expected] if it is still the current notice, so a newer notice is not cut short. */
    fun clearNotice(expected: HudNotice) {
        _notice.compareAndSet(expected, null)
    }

    fun setPendingSendSeconds(seconds: Int?) {
        _pendingSendSeconds.value = seconds
    }

    companion object {
        const val DEFAULT_MAX_TRANSCRIPT_ENTRIES = 200

        /** Full terminal panel, movable in space. */
        const val VIEW_MODE_SPACE = "SPACE"

        /** Glance HUD: one status line, with cards only when the agent needs the user. */
        const val VIEW_MODE_HUD = "HUD"
    }
}
