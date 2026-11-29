package com.infinitespecs.xr

/**
 * Decides what the glance HUD shows. Pure logic, no Android dependency.
 *
 * The glance HUD follows the Android XR AI glasses principles: one line while
 * the agent is idle or working, and a card only when the agent needs the user
 * or has something to report. Everything the full panel offers stays one step
 * away (the full diff behind DETAILS, the log behind the full view).
 */
object GlancePresentation {

    sealed interface Content {
        /** The resting state: a single line. */
        data class StatusLine(val text: String) : Content

        /** A transient message that recedes on its own. */
        data class Notice(val text: String, val isError: Boolean) : Content

        /** A dictated prompt is about to be sent and can still be cancelled. */
        data class PendingSend(val seconds: Int, val text: String) : Content

        /** The agent is waiting for a choice. [summary] stands in for the full detail. */
        data class Decision(
            val title: String,
            val summary: String,
            val options: List<String>,
            val hasDetail: Boolean,
        ) : Content
    }

    data class DiffSummary(val added: Int, val removed: Int)

    /** Counts added/removed lines when [detail] is a unified diff; null for anything else (e.g. a shell command). */
    fun summarizeDiff(detail: String): DiffSummary? {
        val lines = detail.lines()
        if (lines.none { it.startsWith("@@") }) return null
        return DiffSummary(
            added = lines.count { it.startsWith("+") && !it.startsWith("+++") },
            removed = lines.count { it.startsWith("-") && !it.startsWith("---") },
        )
    }

    fun statusText(agentState: String, activity: String, isListening: Boolean): String = when {
        isListening -> "LISTENING"
        agentState == "EXECUTING" -> activity.ifEmpty { "WORKING" }.uppercase()
        agentState == "THINKING" -> "THINKING"
        agentState == "PROCESSING" -> "WORKING"
        agentState == "AWAITING_INPUT" -> "WAITING FOR YOU"
        agentState == "IDLE" -> "READY"
        else -> agentState
    }

    fun content(
        agentState: String,
        prompt: String,
        detail: String,
        options: List<String>,
        activity: String,
        isListening: Boolean,
        notice: HudNotice?,
        pendingSendSeconds: Int?,
        promptInput: String,
    ): Content = when {
        pendingSendSeconds != null -> Content.PendingSend(pendingSendSeconds, promptInput)

        agentState == "AWAITING_INPUT" && options.isNotEmpty() -> {
            val diff = summarizeDiff(detail)
            val firstLine = detail.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            Content.Decision(
                title = prompt.ifEmpty { "Authorize agent action" },
                summary = diff?.let { "+${it.added} / -${it.removed} lines" } ?: firstLine,
                options = options,
                hasDetail = diff != null || detail.lines().count { it.isNotBlank() } > 1,
            )
        }

        notice != null -> Content.Notice(notice.text, notice.isError)

        else -> Content.StatusLine(statusText(agentState, activity, isListening))
    }

    /** Panel height for [content]: a strip for one line, room for a card when a choice is pending. */
    fun panelHeightDp(content: Content): Int = if (content is Content.Decision) DECISION_HEIGHT_DP else LINE_HEIGHT_DP

    const val PANEL_WIDTH_DP = 520
    const val LINE_HEIGHT_DP = 96
    const val DECISION_HEIGHT_DP = 340
}
