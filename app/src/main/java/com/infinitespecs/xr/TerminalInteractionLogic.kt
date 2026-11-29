package com.infinitespecs.xr

/**
 * Decision logic factored out of [MainActivity] so it's unit-testable
 * without an Android runtime. `MainActivity` itself is a `ComponentActivity`
 * and can't be constructed in a plain JVM test; this object holds no
 * Android-framework dependency at all, so it can be tested directly while
 * `MainActivity` stays responsible for the actual state/log side effects.
 */
object TerminalInteractionLogic {

    /** What a selected HUD option should do, given the bridge's current pending-request state. */
    sealed interface AgentInputAction {
        data class SubmitPermission(val decision: String) : AgentInputAction
        data class SubmitQuestion(val answer: String) : AgentInputAction
        data object None : AgentInputAction
    }

    /**
     * A pending permission request takes precedence over a pending question
     * if both are somehow set — this mirrors the original inline `if`/`else if`
     * chain in `MainActivity.submitAgentInput`.
     */
    fun resolveAgentInputAction(
        selectedOption: String,
        hasPendingPermissionRequest: Boolean,
        hasPendingQuestionRequest: Boolean,
    ): AgentInputAction = when {
        hasPendingPermissionRequest -> AgentInputAction.SubmitPermission(selectedOption)
        hasPendingQuestionRequest -> AgentInputAction.SubmitQuestion(selectedOption)
        else -> AgentInputAction.None
    }

    private const val EMULATOR_STT_FALLBACK_TEXT = "Run debug build and test stage rig left"

    /**
     * The Android XR emulator doesn't support on-device speech recognition,
     * so [LocalAndroidSpeechEngine][com.infinitespecs.xr.perception.LocalAndroidSpeechEngine]
     * reports specific error text in that case. Returns the fallback prompt
     * text to inject, or null if [errorMessage] doesn't indicate that case
     * (i.e. a real STT error that should just be logged as-is).
     */
    fun resolveSttFallbackText(errorMessage: String): String? {
        val sttUnavailable = errorMessage.contains("not available", ignoreCase = true) ||
            errorMessage.contains("Client", ignoreCase = true)
        return if (sttUnavailable) EMULATOR_STT_FALLBACK_TEXT else null
    }

    // ── Voice routing ────────────────────────────────────────────────────────

    /** What a finished dictation should do, given what the agent is currently waiting for. */
    sealed interface VoiceAction {
        /** Answer the pending permission request or question with [option] (the option's exact text). */
        data class SelectOption(val option: String) : VoiceAction

        /** Stop the running agent turn. */
        data object Interrupt : VoiceAction

        /** Send [text] to the session as a new prompt. */
        data class SubmitPrompt(val text: String) : VoiceAction

        /** A choice is pending and the transcript matched none of the options. */
        data object Unmatched : VoiceAction

        data object None : VoiceAction
    }

    private val APPROVE_WORDS = setOf("yes", "approve", "allow", "accept", "ok", "okay", "confirm")
    private val DENY_WORDS = setOf("no", "deny", "reject", "decline")
    private val ALWAYS_WORDS = setOf("always", "always allow", "yes always", "allow always")
    private val INTERRUPT_WORDS = setOf("stop", "cancel", "interrupt", "abort")
    private val BUSY_STATES = setOf("THINKING", "EXECUTING", "PROCESSING")

    /** True while the agent is mid-turn, i.e. when an interrupt makes sense. */
    fun isBusy(agentState: String): Boolean = agentState in BUSY_STATES

    private fun normalizeSpeech(text: String): String = text.trim().trimEnd('.', '!', '?', ',').lowercase()

    /**
     * Routes a dictated [transcript].
     *
     * While [options] are on screen the transcript can only pick one of them:
     * speech that matches nothing is reported as [VoiceAction.Unmatched] and
     * never falls through to a prompt, so a misheard "yes" cannot become an
     * instruction to the agent. Approve/deny synonyms only resolve against an
     * option that is literally an approval or a refusal, which keeps them from
     * picking an arbitrary answer to a multiple-choice question.
     */
    fun resolveVoiceAction(
        transcript: String,
        agentState: String,
        options: List<String>,
    ): VoiceAction {
        val spoken = normalizeSpeech(transcript)
        if (spoken.isEmpty()) return VoiceAction.None

        if (options.isNotEmpty()) {
            val byName = options.firstOrNull { normalizeSpeech(it) == spoken }
            val match = byName ?: when (spoken) {
                in APPROVE_WORDS -> options.firstOrNull { normalizeSpeech(it) in APPROVE_WORDS }
                in DENY_WORDS -> options.firstOrNull { normalizeSpeech(it) in DENY_WORDS }
                in ALWAYS_WORDS -> options.firstOrNull { "always" in normalizeSpeech(it) }
                else -> null
            }
            return match?.let { VoiceAction.SelectOption(it) } ?: VoiceAction.Unmatched
        }

        if (isBusy(agentState) && spoken in INTERRUPT_WORDS) return VoiceAction.Interrupt

        return VoiceAction.SubmitPrompt(transcript.trim())
    }
}
