package com.infinitespecs.xr

import com.infinitespecs.xr.MarkdownLite.Block
import com.infinitespecs.xr.MarkdownLite.Span
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownLiteTest {

    @Test
    fun `inline bold and code lose their markers`() {
        assertEquals(
            listOf(
                Span("saved locally but "),
                Span("not yet tested", bold = true),
                Span(". See "),
                Span("config.js", code = true),
            ),
            MarkdownLite.parseInline("saved locally but **not yet tested**. See `config.js`"),
        )
    }

    @Test
    fun `code inside bold keeps both`() {
        assertEquals(
            listOf(Span("run ", bold = true), Span("npm test", bold = true, code = true)),
            MarkdownLite.parseInline("**run `npm test`**"),
        )
    }

    @Test
    fun `unpaired markers from a reply that is still streaming stay as text`() {
        assertEquals(listOf(Span("but **not yet")), MarkdownLite.parseInline("but **not yet"))
        assertEquals(listOf(Span("see `config")), MarkdownLite.parseInline("see `config"))
    }

    @Test
    fun `headings, paragraphs and lists become blocks`() {
        val blocks = MarkdownLite.parse(
            """
            ### Where we left off

            I had just made edits
            across four files.

            - softer turn rate
              - nested
            2. second
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                Block.Heading(listOf(Span("Where we left off"))),
                Block.Paragraph(listOf(Span("I had just made edits across four files."))),
                Block.ListItem("•", depth = 0, spans = listOf(Span("softer turn rate"))),
                Block.ListItem("•", depth = 1, spans = listOf(Span("nested"))),
                Block.ListItem("2.", depth = 0, spans = listOf(Span("second"))),
            ),
            blocks,
        )
    }

    @Test
    fun `fenced code keeps its line breaks and spacing, without the fences`() {
        val blocks = MarkdownLite.parse("Files:\n```\nsrc/rng.js    — seeded\ntest/run.js   — headless\n```\nDone.")
        assertEquals(
            listOf(
                Block.Paragraph(listOf(Span("Files:"))),
                Block.Preformatted("src/rng.js    — seeded\ntest/run.js   — headless"),
                Block.Paragraph(listOf(Span("Done."))),
            ),
            blocks,
        )
    }

    @Test
    fun `an unclosed fence still shows what has arrived`() {
        assertEquals(
            listOf(Block.Preformatted("src/rng.js")),
            MarkdownLite.parse("```js\nsrc/rng.js"),
        )
    }

    @Test
    fun `table rows stay together as preformatted text`() {
        assertEquals(
            listOf(Block.Preformatted("| a | b |\n|---|---|\n| 1 | 2 |"), Block.Paragraph(listOf(Span("after")))),
            MarkdownLite.parse("| a | b |\n|---|---|\n| 1 | 2 |\nafter"),
        )
    }

    @Test
    fun `a horizontal rule is dropped, not shown as dashes`() {
        assertEquals(
            listOf(Block.Paragraph(listOf(Span("one"))), Block.Paragraph(listOf(Span("two")))),
            MarkdownLite.parse("one\n---\ntwo"),
        )
    }
}
