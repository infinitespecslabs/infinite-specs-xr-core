package com.infinitespecs.xr

/**
 * A small markdown reader for agent replies. Pure logic, no Android dependency.
 *
 * Agent output is markdown, and shown raw it is a wall of `#`, `**` and
 * backticks. This turns it into blocks a presenter can lay out: headings,
 * paragraphs, list items and preformatted text. It is deliberately not a full
 * markdown implementation; anything it does not recognise stays as plain text.
 * It is also safe on text that is still streaming: an unclosed fence or an
 * unclosed `**` simply renders as far as it has got.
 */
object MarkdownLite {

    data class Span(val text: String, val bold: Boolean = false, val code: Boolean = false)

    sealed interface Block {
        data class Heading(val spans: List<Span>) : Block

        data class Paragraph(val spans: List<Span>) : Block

        /** A list item. [marker] is a bullet or the item's own number; [depth] is the nesting level. */
        data class ListItem(val marker: String, val depth: Int, val spans: List<Span>) : Block

        /** Text whose line breaks and spacing matter: fenced code and tables. */
        data class Preformatted(val text: String) : Block
    }

    private val HEADING = Regex("""^#{1,6}\s+(.*)$""")
    private val LIST_ITEM = Regex("""^(\s*)([-*+]|\d+[.)])\s+(.*)$""")
    private val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")

    fun parse(text: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val paragraph = mutableListOf<String>()
        val preformatted = mutableListOf<String>()
        var inFence = false

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += Block.Paragraph(parseInline(paragraph.joinToString(" ")))
                paragraph.clear()
            }
        }

        fun flushPreformatted() {
            if (preformatted.isNotEmpty()) {
                blocks += Block.Preformatted(preformatted.joinToString("\n"))
                preformatted.clear()
            }
        }

        for (line in text.lines()) {
            val trimmed = line.trim()
            val isTableRow = !inFence && trimmed.startsWith("|")
            if (!inFence && !isTableRow) flushPreformatted()

            when {
                trimmed.startsWith("```") -> {
                    flushParagraph()
                    if (inFence) flushPreformatted()
                    inFence = !inFence
                }

                inFence -> preformatted += line

                isTableRow -> {
                    flushParagraph()
                    preformatted += trimmed
                }

                trimmed.isEmpty() || RULE.matches(line) -> flushParagraph()

                HEADING.matches(trimmed) -> {
                    flushParagraph()
                    blocks += Block.Heading(parseInline(HEADING.find(trimmed)!!.groupValues[1]))
                }

                LIST_ITEM.matches(line) -> {
                    flushParagraph()
                    val (indent, marker, body) = LIST_ITEM.find(line)!!.destructured
                    blocks += Block.ListItem(
                        marker = if (marker.first().isDigit()) marker else "•",
                        depth = indent.length / 2,
                        spans = parseInline(body),
                    )
                }

                else -> paragraph += trimmed
            }
        }
        flushParagraph()
        flushPreformatted()
        return blocks
    }

    /** Splits one line into plain, `**bold**` and `` `code` `` spans. Unpaired markers stay as text. */
    fun parseInline(line: String, bold: Boolean = false): List<Span> {
        val spans = mutableListOf<Span>()
        val plain = StringBuilder()

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                spans += Span(plain.toString(), bold = bold)
                plain.clear()
            }
        }

        var i = 0
        while (i < line.length) {
            if (line.startsWith("**", i)) {
                val close = line.indexOf("**", i + 2)
                if (close > i + 2) {
                    flushPlain()
                    spans += parseInline(line.substring(i + 2, close), bold = true)
                    i = close + 2
                    continue
                }
            }
            if (line[i] == '`') {
                val close = line.indexOf('`', i + 1)
                if (close > i + 1) {
                    flushPlain()
                    spans += Span(line.substring(i + 1, close), bold = bold, code = true)
                    i = close + 1
                    continue
                }
            }
            plain.append(line[i])
            i++
        }
        flushPlain()
        return spans
    }
}
