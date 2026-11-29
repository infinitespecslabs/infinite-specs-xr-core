package com.infinitespecs.xr

import com.infinitespecs.xr.GlancePresentation.Content
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlancePresentationTest {

    private fun content(
        agentState: String = "IDLE",
        prompt: String = "",
        detail: String = "",
        options: List<String> = emptyList(),
        activity: String = "",
        isListening: Boolean = false,
        notice: HudNotice? = null,
        pendingSendSeconds: Int? = null,
        promptInput: String = "",
    ) = GlancePresentation.content(
        agentState,
        prompt,
        detail,
        options,
        activity,
        isListening,
        notice,
        pendingSendSeconds,
        promptInput,
    )

    private val diff = """
        --- a/Foo.kt
        +++ b/Foo.kt
        @@ -1,3 +1,4 @@
         val a = 1
        -val b = 2
        +val b = 3
        +val c = 4
    """.trimIndent()

    @Test
    fun `idle and working states are a single line`() {
        assertEquals(Content.StatusLine("READY"), content())
        assertEquals(Content.StatusLine("THINKING"), content(agentState = "THINKING"))
        assertEquals(
            Content.StatusLine("RUNNING BASH"),
            content(agentState = "EXECUTING", activity = "Running Bash"),
        )
        assertEquals(Content.StatusLine("WORKING"), content(agentState = "EXECUTING"))
        assertEquals(Content.StatusLine("LISTENING"), content(agentState = "THINKING", isListening = true))
    }

    @Test
    fun `a diff is summarised by its added and removed line counts`() {
        assertEquals(GlancePresentation.DiffSummary(added = 2, removed = 1), GlancePresentation.summarizeDiff(diff))
        assertNull(GlancePresentation.summarizeDiff("curl -sI https://example.com"))
    }

    @Test
    fun `a pending diff becomes a card with the summary and the full diff on request`() {
        assertEquals(
            Content.Decision(
                title = "Edit Foo.kt",
                summary = "+2 / -1 lines",
                options = listOf("Yes", "No"),
                hasDetail = true,
            ),
            content(agentState = "AWAITING_INPUT", prompt = "Edit Foo.kt", detail = diff, options = listOf("Yes", "No")),
        )
    }

    @Test
    fun `a one-line command is shown whole, with nothing more to open`() {
        assertEquals(
            Content.Decision(
                title = "Authorize agent action",
                summary = "curl -sI https://example.com",
                options = listOf("Yes", "No"),
                hasDetail = false,
            ),
            content(agentState = "AWAITING_INPUT", detail = "curl -sI https://example.com", options = listOf("Yes", "No")),
        )
    }

    @Test
    fun `a pending choice outranks a notice, and a notice outranks the status line`() {
        val notice = HudNotice("FAILED", isError = true)
        assertEquals(Content.Notice("FAILED", isError = true), content(notice = notice))
        val decision = content(agentState = "AWAITING_INPUT", options = listOf("Yes", "No"), notice = notice)
        assertEquals(listOf("Yes", "No"), (decision as Content.Decision).options)
    }

    @Test
    fun `a queued dictated prompt shows its countdown first`() {
        assertEquals(
            Content.PendingSend(seconds = 2, text = "run the tests"),
            content(pendingSendSeconds = 2, promptInput = "run the tests", notice = HudNotice("DONE")),
        )
    }

    @Test
    fun `the panel is a strip unless a choice is pending`() {
        assertEquals(GlancePresentation.LINE_HEIGHT_DP, GlancePresentation.panelHeightDp(Content.StatusLine("READY")))
        assertEquals(GlancePresentation.LINE_HEIGHT_DP, GlancePresentation.panelHeightDp(Content.Notice("DONE", false)))
        assertEquals(
            GlancePresentation.DECISION_HEIGHT_DP,
            GlancePresentation.panelHeightDp(Content.Decision("t", "s", listOf("Yes"), hasDetail = false)),
        )
    }
}
