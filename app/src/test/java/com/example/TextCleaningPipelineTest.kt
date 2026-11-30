package com.example

import com.example.audio.SentenceFilter
import com.example.data.model.SkipChoices
import com.example.pdf.PageRawContent
import com.example.pdf.PositionedPiece
import com.example.pdf.RawLine
import com.example.pdf.TextCleaningPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCleaningPipelineTest {

    private fun line(
        page: Int,
        text: String,
        left: Float = 0.10f,
        top: Float,
        right: Float = 0.88f,
        bottom: Float = top + 0.02f,
        fontSize: Float = 11f,
        bold: Boolean = false,
        pieces: List<PositionedPiece> = emptyList()
    ) = RawLine(
        pageNumber = page,
        text = text,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        fontSize = fontSize,
        isBold = bold,
        pieces = pieces
    )

    @Test
    fun rules1To6_filtersMarginsRepeatingHeadersFootersPageNumbersAndFootnotesWhileKeepingHeadingsAndTitlePage() {
        val pages = (0..4).map { p ->
            val lines = mutableListOf<RawLine>()
            // Rule 1: Outer 3% strip edge artifact (should be dropped completely)
            lines.add(line(p, "EDGE ARTIFACT", left = 0.005f, top = 0.50f, right = 0.02f))
            // Rule 2: Repeating header across all 5 pages
            lines.add(line(p, "Annual Report 2026 - Section ${p + 1}", top = 0.05f))
            // Rule 3: Page number in bottom band
            lines.add(line(p, "Page ${p + 1} of 5", top = 0.92f))

            if (p == 0) {
                // Rule 6: Title page heading preserved even near top
                lines.add(line(p, "The Quiet Reading Room", top = 0.14f, fontSize = 20f, bold = true))
            } else {
                // Rule 5: Regular heading
                lines.add(line(p, "Chapter $p Overview", top = 0.18f, fontSize = 15f, bold = true))
            }

            // Body paragraph
            lines.add(line(p, "This is the main body text for page ${p + 1}. It explains key concepts clearly.", top = 0.30f))
            // Rule 4: Small footnote near bottom
            lines.add(line(p, "1 See appendix for additional notes.", top = 0.80f, fontSize = 8f))

            PageRawContent(pageNumber = p, lines = lines, hasPictures = false, isScannedPage = false)
        }

        val prepared = TextCleaningPipeline.process(documentId = 1L, pages = pages)
        val spoken = SentenceFilter.filterReadable(prepared.sentences, SkipChoices())

        // Outer margin artifact removed completely
        assertFalse(prepared.sentences.any { "EDGE ARTIFACT" in it.text })
        // Repeating header & page numbers skipped by default
        assertFalse(spoken.any { "Annual Report" in it.text })
        assertFalse(spoken.any { it.text.startsWith("Page ") })
        // Footnotes skipped by default
        assertFalse(spoken.any { "See appendix" in it.text })
        // Title page & chapter headings preserved and added to Contents
        assertTrue(prepared.headings.any { it.title == "The Quiet Reading Room" })
        assertTrue(prepared.headings.any { it.title == "Chapter 1 Overview" })
        // Turning off skipFootnotes brings footnotes back cleanly
        val withFootnotes = SentenceFilter.filterReadable(
            prepared.sentences,
            SkipChoices(skipFootnotes = false)
        )
        assertTrue(withFootnotes.any { "See appendix" in it.text })
    }

    @Test
    fun rule7_readsTwoColumnsDownFirstColumnThenSecondColumn() {
        val page = PageRawContent(
            pageNumber = 0,
            lines = listOf(
                line(0, "Left column first line.", left = 0.08f, top = 0.20f, right = 0.45f),
                line(0, "Right column first line.", left = 0.55f, top = 0.20f, right = 0.90f),
                line(0, "Left column second line.", left = 0.08f, top = 0.24f, right = 0.45f),
                line(0, "Right column second line.", left = 0.55f, top = 0.24f, right = 0.90f),
                line(0, "Left column third line.", left = 0.08f, top = 0.28f, right = 0.45f),
                line(0, "Right column third line.", left = 0.55f, top = 0.28f, right = 0.90f),
                line(0, "Left column fourth line.", left = 0.08f, top = 0.32f, right = 0.45f),
                line(0, "Right column fourth line.", left = 0.55f, top = 0.32f, right = 0.90f)
            ),
            hasPictures = false,
            isScannedPage = false
        )

        val prepared = TextCleaningPipeline.process(documentId = 1L, pages = listOf(page))
        val spokenText = SentenceFilter.filterReadable(prepared.sentences, SkipChoices())
            .joinToString(" ") { it.text }

        val leftFourthIdx = spokenText.indexOf("Left column fourth line.")
        val rightFirstIdx = spokenText.indexOf("Right column first line.")
        assertTrue("Left column should finish before right column starts", leftFourthIdx in 0 until rightFirstIdx)
    }

    @Test
    fun rules8To13_joinsHyphensCrossPageListsLinksSymbolsAndRespectsAbbreviations() {
        val page0 = PageRawContent(
            pageNumber = 0,
            lines = listOf(
                line(0, "Dr. J. K. Smith reported 45% growth & $120 revenue at https://example.com/report.", top = 0.20f),
                line(0, "• First bullet item", top = 0.30f),
                line(0, "1. First numbered step", top = 0.36f),
                line(0, "2. Second numbered step", top = 0.40f),
                line(0, "This paragraph shares vital informa-", top = 0.80f)
            ),
            hasPictures = true,
            isScannedPage = false
        )
        val page1 = PageRawContent(
            pageNumber = 1,
            lines = listOf(
                line(1, "tion across a page boundary cleanly.", top = 0.16f)
            ),
            hasPictures = false,
            isScannedPage = false
        )

        val prepared = TextCleaningPipeline.process(documentId = 1L, pages = listOf(page0, page1))
        val spoken = SentenceFilter.filterReadable(prepared.sentences, SkipChoices())

        // Rule 12 & 13: Abbreviations not split, % -> percent, & -> and, $120 -> 120 dollars, URL -> link
        val firstSentence = spoken.first().text
        assertTrue(firstSentence.startsWith("Dr. J. K. Smith"))
        assertTrue("45 percent" in firstSentence)
        assertTrue("and" in firstSentence)
        assertTrue("120 dollars" in firstSentence)
        assertTrue("link" in firstSentence)
        assertFalse("https://" in firstSentence)
        // Full links preserved when readWebLinksInFull is toggled on
        assertTrue("https://example.com/report." in spoken.first().spokenTextFullLinks)

        // Rule 9: Bullet stripped, numbered list read as "One, ...", "Two, ..."
        assertTrue(spoken.any { it.text == "First bullet item" })
        assertTrue(spoken.any { it.text == "One, First numbered step" })
        assertTrue(spoken.any { it.text == "Two, Second numbered step" })

        // Rule 8: Hyphenated word rejoined across page break
        assertTrue(spoken.any { "vital information across a page boundary cleanly." in it.text })

        // Rule 11: Picture placeholder hidden by default, shown when enabled
        assertFalse(spoken.any { it.text == "There is a picture here." })
        val withPictures = SentenceFilter.filterReadable(
            prepared.sentences,
            SkipChoices(sayPictureNotice = true)
        )
        assertTrue(withPictures.any { it.text == "There is a picture here." })
    }

    @Test
    fun rule10_detectsTableAndRespectsSkipTablesToggle() {
        fun tableRow(top: Float, c1: String, c2: String, c3: String) = line(
            page = 0,
            text = "$c1 $c2 $c3",
            top = top,
            pieces = listOf(
                PositionedPiece(c1, 0.10f, top, 0.25f, top + 0.02f, 11f, false),
                PositionedPiece(c2, 0.40f, top, 0.55f, top + 0.02f, 11f, false),
                PositionedPiece(c3, 0.70f, top, 0.85f, top + 0.02f, 11f, false)
            )
        )

        val page = PageRawContent(
            pageNumber = 0,
            lines = listOf(
                tableRow(0.20f, "Item", "Qty", "Price"),
                tableRow(0.24f, "Books", "10", "50"),
                tableRow(0.28f, "Pens", "25", "12")
            ),
            hasPictures = false,
            isScannedPage = false
        )

        val prepared = TextCleaningPipeline.process(documentId = 1L, pages = listOf(page))
        val skipped = SentenceFilter.filterReadable(prepared.sentences, SkipChoices(skipTables = true))
        assertEquals(listOf("There is a table here."), skipped.map { it.text })

        val readRowByRow = SentenceFilter.filterReadable(prepared.sentences, SkipChoices(skipTables = false))
        assertEquals(3, readRowByRow.size)
        assertTrue(readRowByRow[0].text.contains("Item"))
    }
}
