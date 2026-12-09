package com.onegoal.mcq

import com.onegoal.mcq.ui.components.MarkdownParser
import com.onegoal.mcq.ui.components.MdBlock
import com.onegoal.mcq.ui.components.MdInline
import com.onegoal.mcq.ui.components.MdSpan
import com.onegoal.mcq.ui.components.MdStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownParserTest {

    private fun styled(inline: MdInline, style: MdStyle): List<String> =
        inline.spans.filter { it.style == style }.map { inline.text.substring(it.start, it.end) }

    @Test
    fun answerFromTheAppScreenshotIsParsedIntoBoldHeadingAndNumberedList() {
        val answer = """
            Samundar ka rang nila hone ka kaaran hai.

            **Vyakhya:**
            1. **Roshni ka vibhajan:** Jab surya ki roshni paani par padti hai.
            2. **Nili wavelengths ki absorption:** Paani laal rang ko
            zyada absorb karta hai.
        """.trimIndent()

        val blocks = MarkdownParser.parse(answer)

        assertEquals(4, blocks.size)
        val title = blocks[1] as MdBlock.Paragraph
        assertEquals("Vyakhya:", title.text.text)
        assertEquals(listOf("Vyakhya:"), styled(title.text, MdStyle.Bold))

        val first = blocks[2] as MdBlock.ListItem
        assertEquals("1.", first.marker)
        assertEquals("Roshni ka vibhajan: Jab surya ki roshni paani par padti hai.", first.text.text)
        assertEquals(listOf("Roshni ka vibhajan:"), styled(first.text, MdStyle.Bold))

        val second = blocks[3] as MdBlock.ListItem
        assertEquals("2.", second.marker)
        assertEquals("Nili wavelengths ki absorption: Paani laal rang ko\nzyada absorb karta hai.", second.text.text)
    }

    @Test
    fun headingsBulletsCodeQuotesRulesAndImages() {
        val blocks = MarkdownParser.parse(
            """
            ## Steps
            - one
              - nested
            * two
            ```
            val x = 1
            ```
            > note this
            ---
            ![Water cycle](https://example.com/cycle.png)
            """.trimIndent(),
        )

        assertEquals(MdBlock.Heading(2, MdInline("Steps")), blocks[0])
        assertEquals(MdBlock.ListItem("•", false, 0, MdInline("one")), blocks[1])
        assertEquals(1, (blocks[2] as MdBlock.ListItem).depth)
        assertEquals(MdBlock.ListItem("•", false, 0, MdInline("two")), blocks[3])
        assertEquals(MdBlock.Code("val x = 1"), blocks[4])
        assertEquals(MdBlock.Quote(MdInline("note this")), blocks[5])
        assertEquals(MdBlock.Rule, blocks[6])
        assertEquals(MdBlock.Image("Water cycle", "https://example.com/cycle.png"), blocks[7])
    }

    @Test
    fun inlineStylesAndLinks() {
        val inline = MarkdownParser.parseInline("Use *care*, `H2O` and ~~old~~ [docs](https://a.b/c) or ***both***.")

        assertEquals("Use care, H2O and old docs or both.", inline.text)
        assertEquals(listOf("care", "both"), styled(inline, MdStyle.Italic))
        assertEquals(listOf("both"), styled(inline, MdStyle.Bold))
        assertEquals(listOf("H2O"), styled(inline, MdStyle.Code))
        assertEquals(listOf("old"), styled(inline, MdStyle.Strike))
        assertEquals(listOf(MdSpan(22, 26, MdStyle.Link, "https://a.b/c")), inline.spans.filter { it.style == MdStyle.Link })
    }

    @Test
    fun loneMarkersAndSnakeCaseStayAsTyped() {
        assertEquals(MdInline("2 * 3 * 4 = 24"), MarkdownParser.parseInline("2 * 3 * 4 = 24"))
        assertEquals(MdInline("snake_case_name and **open"), MarkdownParser.parseInline("snake_case_name and **open"))
        assertEquals(MdInline("a*b"), MarkdownParser.parseInline("a\\*b"))
    }
}
