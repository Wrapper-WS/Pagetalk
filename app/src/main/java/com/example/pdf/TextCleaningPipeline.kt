package com.example.pdf

import com.example.data.db.HeadingEntity
import com.example.data.db.SentenceEntity
import com.example.data.model.RectBox
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class PositionedPiece(
    val text: String,
    val left: Float,   // normalized 0..1
    val top: Float,    // normalized 0..1 (top of page = 0)
    val right: Float,  // normalized 0..1
    val bottom: Float, // normalized 0..1
    val fontSize: Float,
    val isBold: Boolean
)

data class RawLine(
    val pageNumber: Int, // 0-based
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val fontSize: Float,
    val isBold: Boolean,
    val pieces: List<PositionedPiece> = emptyList()
)

data class PageRawContent(
    val pageNumber: Int, // 0-based
    val lines: List<RawLine>,
    val hasPictures: Boolean,
    val isScannedPage: Boolean
)

data class PreparedDocumentContent(
    val sentences: List<SentenceEntity>,
    val headings: List<HeadingEntity>,
    val detectedLanguageTag: String?
)

object TextCleaningPipeline {

    private val json = Json { encodeDefaults = false }

    private val romanNumeralRegex = Regex(
        "^(?i)M{0,4}(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})$"
    )
    private val pageNumberBandRegexes = listOf(
        Regex("^\\d{1,5}$"),
        Regex("^(?i)page\\s+\\d{1,5}(\\s+of\\s+\\d{1,5})?$"),
        Regex("^\\d{1,5}\\s+(?i)of\\s+\\d{1,5}$"),
        Regex("^[-–—•·]\\s*\\d{1,5}\\s*[-–—•·]$"),
        Regex("^\\d{1,5}\\s*[|•·—–-]\\s*.{1,60}$"),
        Regex("^.{1,60}\\s*[|•·—–-]\\s*\\d{1,5}$")
    )
    private val bulletPrefixRegex = Regex("^\\s*([•▪▫◦‣⁃●○■□◆◇★☆➤➣➢→⇒✓✔\\-*+])\\s+")
    private val numberedListRegex = Regex("^\\s*(\\d{1,2})[.)]\\s+(.+)$")
    private val urlRegex = Regex("(?:https?://|www\\.)\\S+", RegexOption.IGNORE_CASE)
    private val footnoteStartRegex = Regex("^(\\d{1,3}[.)]?|[*†‡§¶])\\s+\\S+")
    private val emojiAndSymbolRegex = Regex("[\\p{So}\\p{Cs}]+")
    private val dottedLeaderRegex = Regex("\\s*[.·•_]{4,}\\s*")
    private val abbreviations = setOf(
        "dr.", "mr.", "mrs.", "ms.", "prof.", "sr.", "jr.", "st.",
        "fig.", "no.", "nos.", "vol.", "ch.", "p.", "pp.", "e.g.",
        "i.e.", "vs.", "etc.", "al.", "inc.", "ltd.", "corp.", "dept.",
        "jan.", "feb.", "mar.", "apr.", "jun.", "jul.", "aug.", "sep.",
        "sept.", "oct.", "nov.", "dec.", "u.s.", "u.k.", "a.m.", "p.m."
    )

    private val spokenOrdinals = mapOf(
        1 to "One", 2 to "Two", 3 to "Three", 4 to "Four", 5 to "Five",
        6 to "Six", 7 to "Seven", 8 to "Eight", 9 to "Nine", 10 to "Ten",
        11 to "Eleven", 12 to "Twelve", 13 to "Thirteen", 14 to "Fourteen",
        15 to "Fifteen", 16 to "Sixteen", 17 to "Seventeen", 18 to "Eighteen",
        19 to "Nineteen", 20 to "Twenty"
    )

    fun normalizePattern(text: String): String {
        return text.trim()
            .replace(Regex("\\d+"), "#")
            .replace(Regex("\\s+"), " ")
            .lowercase()
    }

    fun process(
        documentId: Long,
        pages: List<PageRawContent>,
        userSkipPatterns: Set<String> = emptySet(),
        tablePlaceholderText: String = "There is a table here.",
        picturePlaceholderText: String = "There is a picture here."
    ): PreparedDocumentContent {
        if (pages.isEmpty()) {
            return PreparedDocumentContent(emptyList(), emptyList(), null)
        }

        // Compute median body font size across document
        val allFontSizes = pages.flatMap { it.lines }
            .filter { it.text.length >= 20 && it.fontSize > 0f }
            .map { it.fontSize }
            .sorted()
        val medianBodySize = if (allFontSizes.isNotEmpty()) {
            allFontSizes[allFontSizes.size / 2]
        } else {
            11f
        }

        // Rule 2: Repeating headers and footers (top 12% and bottom 12%, odd & even compared separately)
        val repeatingHeaderFooterPatterns = detectRepeatingHeadersAndFooters(pages)

        val sentences = mutableListOf<SentenceEntity>()
        val headings = mutableListOf<HeadingEntity>()
        var orderIndex = 0
        var paragraphIndex = 0

        // Track cross-page paragraph continuation (Rule 8)
        var pendingCarryText: String? = null
        var pendingCarryFullLinks: String? = null
        var pendingCarryPage: Int = 0
        val pendingCarryBounds: MutableList<RectBox> = mutableListOf()

        fun flushPendingCarry() {
            val carry = pendingCarryText ?: return
            val full = pendingCarryFullLinks ?: carry
            val splitList = splitIntoSentences(carry, full)
            val boundsGroups = distributeBoundsByLength(pendingCarryBounds.toList(), splitList.map { it.first })
            splitList.forEachIndexed { idx, (displayS, fullLinkS) ->
                val pattern = normalizePattern(displayS)
                sentences.add(
                    SentenceEntity(
                        documentId = documentId,
                        orderIndex = orderIndex++,
                        paragraphIndex = paragraphIndex,
                        pageNumber = pendingCarryPage,
                        text = displayS,
                        spokenTextFullLinks = fullLinkS,
                        normalizedPattern = pattern,
                        isUserSkipped = pattern in userSkipPatterns,
                        boundsJson = json.encodeToString(boundsGroups[idx])
                    )
                )
            }
            paragraphIndex++
            pendingCarryText = null
            pendingCarryFullLinks = null
            pendingCarryBounds.clear()
        }

        val sortedPages = pages.sortedBy { it.pageNumber }
        for (page in sortedPages) {
            val isTitlePage = page.pageNumber == 0

            // Rule 1 & Rule 11: Outer 3% margin strip filter + drop decorative watermark lines
            val marginFilteredLines = page.lines.filter { line ->
                val centerX = (line.left + line.right) / 2f
                val centerY = (line.top + line.bottom) / 2f
                val insideMargins = centerX in 0.03f..0.97f && centerY in 0.03f..0.97f
                val isLikelyWatermark = !isTitlePage &&
                    line.fontSize >= medianBodySize * 3.4f &&
                    line.text.trim().length <= 30 &&
                    centerY in 0.25f..0.75f
                insideMargins && !isLikelyWatermark && line.text.isNotBlank()
            }

            // Rule 7: Detect 2 or 3 columns and read each column fully before the next
            val orderedLines = orderLinesByColumns(marginFilteredLines)

            // Rule 10: Detect table blocks (aligned cell grids)
            val tableLineIndices = detectTableLineIndices(orderedLines)

            var i = 0
            while (i < orderedLines.size) {
                if (i in tableLineIndices) {
                    flushPendingCarry()
                    val tableLines = mutableListOf<RawLine>()
                    while (i < orderedLines.size && i in tableLineIndices) {
                        tableLines.add(orderedLines[i])
                        i++
                    }
                    val tableBounds = tableLines.map { RectBox(it.left, it.top, it.right, it.bottom) }
                    sentences.add(
                        SentenceEntity(
                            documentId = documentId,
                            orderIndex = orderIndex++,
                            paragraphIndex = paragraphIndex,
                            pageNumber = page.pageNumber,
                            text = tablePlaceholderText,
                            spokenTextFullLinks = tablePlaceholderText,
                            normalizedPattern = normalizePattern(tablePlaceholderText),
                            isTablePlaceholder = true,
                            boundsJson = json.encodeToString(tableBounds.take(4))
                        )
                    )
                    for (row in tableLines) {
                        val cleaned = cleanSymbolsAndLinks(row.text, fullLinks = false)
                        val cleanedFull = cleanSymbolsAndLinks(row.text, fullLinks = true)
                        if (cleaned.isNotBlank()) {
                            val pattern = normalizePattern(cleaned)
                            sentences.add(
                                SentenceEntity(
                                    documentId = documentId,
                                    orderIndex = orderIndex++,
                                    paragraphIndex = paragraphIndex,
                                    pageNumber = page.pageNumber,
                                    text = cleaned,
                                    spokenTextFullLinks = cleanedFull,
                                    normalizedPattern = pattern,
                                    isTableRow = true,
                                    isUserSkipped = pattern in userSkipPatterns,
                                    boundsJson = json.encodeToString(listOf(RectBox(row.left, row.top, row.right, row.bottom)))
                                )
                            )
                        }
                    }
                    paragraphIndex++
                    continue
                }

                val line = orderedLines[i]
                val trimmed = line.text.trim()
                val inTopBand = line.top < 0.12f
                val inBottomBand = line.bottom > 0.88f
                val inCorner = (line.left < 0.14f || line.right > 0.86f) && (line.top < 0.14f || line.bottom > 0.86f)
                val normalizedLine = normalizePattern(trimmed)
                val bandTag = if (inTopBand) "T" else "B"
                val parityKey = "${page.pageNumber % 2}|$bandTag|$normalizedLine"

                // Rule 2: Repeating header or footer
                val isRepeatingHF = (inTopBand || inBottomBand) &&
                    (parityKey in repeatingHeaderFooterPatterns || "ALL|$bandTag|$normalizedLine" in repeatingHeaderFooterPatterns)

                // Rule 3: Page numbers (top/bottom band or lone corner number anywhere)
                val isPageNum = ((inTopBand || inBottomBand) && isPageNumberLine(trimmed) && !isTitlePage) ||
                    (inCorner && trimmed.matches(Regex("^\\d{1,5}$")) && !isTitlePage)

                if (isRepeatingHF || isPageNum) {
                    val cleaned = cleanSymbolsAndLinks(trimmed, fullLinks = false)
                    if (cleaned.isNotBlank()) {
                        sentences.add(
                            SentenceEntity(
                                documentId = documentId,
                                orderIndex = orderIndex++,
                                paragraphIndex = paragraphIndex++,
                                pageNumber = page.pageNumber,
                                text = cleaned,
                                spokenTextFullLinks = cleanSymbolsAndLinks(trimmed, fullLinks = true),
                                normalizedPattern = normalizedLine,
                                isHeaderFooter = isRepeatingHF,
                                isPageNumber = isPageNum,
                                isUserSkipped = normalizedLine in userSkipPatterns,
                                boundsJson = json.encodeToString(listOf(RectBox(line.left, line.top, line.right, line.bottom)))
                            )
                        )
                    }
                    i++
                    continue
                }

                // Rule 4: Footnotes (smaller text in lower part starting with number or symbol)
                val isFootnoteLine = line.top > 0.65f &&
                    line.fontSize > 0f &&
                    line.fontSize < medianBodySize * 0.88f &&
                    footnoteStartRegex.containsMatchIn(trimmed)
                if (isFootnoteLine) {
                    flushPendingCarry()
                    val footLines = mutableListOf(line)
                    var j = i + 1
                    while (j < orderedLines.size &&
                        orderedLines[j].top > 0.65f &&
                        orderedLines[j].fontSize < medianBodySize * 0.88f &&
                        abs(orderedLines[j].top - footLines.last().bottom) < 0.03f &&
                        !footnoteStartRegex.containsMatchIn(orderedLines[j].text.trim())
                    ) {
                        footLines.add(orderedLines[j])
                        j++
                    }
                    val merged = joinLinesWithHyphens(footLines.map { it.text })
                    val cleaned = cleanSymbolsAndLinks(merged, fullLinks = false)
                    val cleanedFull = cleanSymbolsAndLinks(merged, fullLinks = true)
                    if (cleaned.isNotBlank()) {
                        val pattern = normalizePattern(cleaned)
                        sentences.add(
                            SentenceEntity(
                                documentId = documentId,
                                orderIndex = orderIndex++,
                                paragraphIndex = paragraphIndex++,
                                pageNumber = page.pageNumber,
                                text = cleaned,
                                spokenTextFullLinks = cleanedFull,
                                normalizedPattern = pattern,
                                isFootnote = true,
                                isUserSkipped = pattern in userSkipPatterns,
                                boundsJson = json.encodeToString(footLines.map { RectBox(it.left, it.top, it.right, it.bottom) })
                            )
                        )
                    }
                    i = j
                    continue
                }

                // Rule 5 & Rule 6: Headings (and title page title/author protection)
                val isHeading = isLikelyHeading(line, medianBodySize, isTitlePage, inTopBand)
                if (isHeading) {
                    flushPendingCarry()
                    val headingLines = mutableListOf(line)
                    var j = i + 1
                    while (j < orderedLines.size &&
                        j !in tableLineIndices &&
                        abs(orderedLines[j].fontSize - line.fontSize) < 1.0f &&
                        orderedLines[j].isBold == line.isBold &&
                        abs(orderedLines[j].top - headingLines.last().bottom) < 0.035f &&
                        (headingLines.sumOf { it.text.length } + orderedLines[j].text.length) < 120
                    ) {
                        headingLines.add(orderedLines[j])
                        j++
                    }
                    val headingText = cleanSymbolsAndLinks(
                        joinLinesWithHyphens(headingLines.map { it.text }),
                        fullLinks = false
                    )
                    if (headingText.isNotBlank()) {
                        val pattern = normalizePattern(headingText)
                        val level = when {
                            line.fontSize >= medianBodySize * 1.45f -> 1
                            line.fontSize >= medianBodySize * 1.2f -> 2
                            else -> 3
                        }
                        headings.add(
                            HeadingEntity(
                                documentId = documentId,
                                title = headingText,
                                pageNumber = page.pageNumber,
                                sentenceIndex = orderIndex,
                                level = level
                            )
                        )
                        sentences.add(
                            SentenceEntity(
                                documentId = documentId,
                                orderIndex = orderIndex++,
                                paragraphIndex = paragraphIndex++,
                                pageNumber = page.pageNumber,
                                text = headingText,
                                spokenTextFullLinks = headingText,
                                normalizedPattern = pattern,
                                isHeading = true,
                                isUserSkipped = pattern in userSkipPatterns,
                                boundsJson = json.encodeToString(headingLines.map { RectBox(it.left, it.top, it.right, it.bottom) })
                            )
                        )
                    }
                    i = j
                    continue
                }

                // Rule 9: Lists (bulleted or numbered)
                val bulletMatch = bulletPrefixRegex.find(trimmed)
                val numberedMatch = numberedListRegex.find(trimmed)
                if (bulletMatch != null || numberedMatch != null) {
                    flushPendingCarry()
                    val itemLines = mutableListOf(line)
                    var j = i + 1
                    while (j < orderedLines.size &&
                        j !in tableLineIndices &&
                        !bulletPrefixRegex.containsMatchIn(orderedLines[j].text.trim()) &&
                        !numberedListRegex.containsMatchIn(orderedLines[j].text.trim()) &&
                        abs(orderedLines[j].top - itemLines.last().bottom) < 0.028f &&
                        !isLikelyHeading(orderedLines[j], medianBodySize, isTitlePage, orderedLines[j].top < 0.12f)
                    ) {
                        itemLines.add(orderedLines[j])
                        j++
                    }
                    val merged = joinLinesWithHyphens(itemLines.map { it.text })
                    val stripped = when {
                        numberedMatch != null -> {
                            val num = numberedMatch.groupValues[1].toIntOrNull()
                            val rest = merged.replaceFirst(Regex("^\\s*\\d{1,2}[.)]\\s+"), "")
                            val spokenNum = num?.let { spokenOrdinals[it] ?: it.toString() } ?: ""
                            if (spokenNum.isNotBlank()) "$spokenNum, $rest" else rest
                        }
                        else -> merged.replaceFirst(bulletPrefixRegex, "")
                    }
                    val cleaned = cleanSymbolsAndLinks(stripped, fullLinks = false)
                    val cleanedFull = cleanSymbolsAndLinks(stripped, fullLinks = true)
                    if (cleaned.isNotBlank()) {
                        val pattern = normalizePattern(cleaned)
                        sentences.add(
                            SentenceEntity(
                                documentId = documentId,
                                orderIndex = orderIndex++,
                                paragraphIndex = paragraphIndex++,
                                pageNumber = page.pageNumber,
                                text = cleaned,
                                spokenTextFullLinks = cleanedFull,
                                normalizedPattern = pattern,
                                isListItem = true,
                                isUserSkipped = pattern in userSkipPatterns,
                                boundsJson = json.encodeToString(itemLines.map { RectBox(it.left, it.top, it.right, it.bottom) })
                            )
                        )
                    }
                    i = j
                    continue
                }

                // Rule 8: Group consecutive body lines into a flowing paragraph
                val paraLines = mutableListOf(line)
                var j = i + 1
                while (j < orderedLines.size && j !in tableLineIndices) {
                    val prev = paraLines.last()
                    val next = orderedLines[j]
                    val nextTrimmed = next.text.trim()
                    val nextTopBand = next.top < 0.12f
                    val nextBottomBand = next.bottom > 0.88f
                    val nextNorm = normalizePattern(nextTrimmed)
                    val nextBandTag = if (nextTopBand) "T" else "B"
                    val nextParityKey = "${page.pageNumber % 2}|$nextBandTag|$nextNorm"
                    val isNextHF = (nextTopBand || nextBottomBand) &&
                        (nextParityKey in repeatingHeaderFooterPatterns ||
                            "ALL|$nextBandTag|$nextNorm" in repeatingHeaderFooterPatterns ||
                            (isPageNumberLine(nextTrimmed) && !isTitlePage))
                    if (isNextHF) break
                    if (bulletPrefixRegex.containsMatchIn(nextTrimmed) || numberedListRegex.containsMatchIn(nextTrimmed)) break
                    if (isLikelyHeading(next, medianBodySize, isTitlePage, nextTopBand)) break
                    if (next.top > 0.65f && next.fontSize < medianBodySize * 0.88f && footnoteStartRegex.containsMatchIn(nextTrimmed)) break

                    val verticalGap = next.top - prev.bottom
                    val lineHeight = max(0.014f, prev.bottom - prev.top)
                    val newColumnJump = verticalGap < -0.05f
                    val largeParagraphGap = verticalGap > lineHeight * 1.45f
                    val indentedNewParagraph = (next.left - prev.left) > 0.035f && prev.text.trim().endsWithAny('.', '?', '!', '"', '”')
                    if (newColumnJump || largeParagraphGap || indentedNewParagraph) break

                    paraLines.add(next)
                    j++
                }

                val mergedPara = joinLinesWithHyphens(paraLines.map { it.text })
                val cleanedPara = cleanSymbolsAndLinks(mergedPara, fullLinks = false)
                val cleanedFullPara = cleanSymbolsAndLinks(mergedPara, fullLinks = true)
                val paraBounds = paraLines.map { RectBox(it.left, it.top, it.right, it.bottom) }

                if (cleanedPara.isNotBlank()) {
                    if (pendingCarryText != null) {
                        val combinedDisplay = joinCrossPageText(pendingCarryText!!, cleanedPara)
                        val combinedFull = joinCrossPageText(pendingCarryFullLinks ?: pendingCarryText!!, cleanedFullPara)
                        val splitList = splitIntoSentences(combinedDisplay, combinedFull)
                        val tailBounds = if (splitList.size > 1) {
                            distributeBoundsByLength(paraBounds, splitList.drop(1).map { it.first })
                        } else {
                            emptyList()
                        }
                        splitList.forEachIndexed { idx, (displayS, fullLinkS) ->
                            val pattern = normalizePattern(displayS)
                            val targetPage = if (idx == 0) pendingCarryPage else page.pageNumber
                            val targetBounds = if (idx == 0) pendingCarryBounds.toList() else tailBounds[idx - 1]
                            sentences.add(
                                SentenceEntity(
                                    documentId = documentId,
                                    orderIndex = orderIndex++,
                                    paragraphIndex = paragraphIndex,
                                    pageNumber = targetPage,
                                    text = displayS,
                                    spokenTextFullLinks = fullLinkS,
                                    normalizedPattern = pattern,
                                    isUserSkipped = pattern in userSkipPatterns,
                                    boundsJson = json.encodeToString(targetBounds)
                                )
                            )
                        }
                        paragraphIndex++
                        pendingCarryText = null
                        pendingCarryFullLinks = null
                        pendingCarryBounds.clear()
                    } else {
                        val isLastOnPage = j >= orderedLines.size
                        val endsWithoutPunctuation = !cleanedPara.trim().endsWithAny('.', '?', '!', ':', ';', '"', '”', ')')
                        if (isLastOnPage && endsWithoutPunctuation && page.pageNumber < sortedPages.last().pageNumber) {
                            pendingCarryText = cleanedPara
                            pendingCarryFullLinks = cleanedFullPara
                            pendingCarryPage = page.pageNumber
                            pendingCarryBounds.clear()
                            pendingCarryBounds.addAll(paraBounds)
                        } else {
                            val splitList = splitIntoSentences(cleanedPara, cleanedFullPara)
                            val sentenceBoundsGroups = distributeBoundsByLength(paraBounds, splitList.map { it.first })
                            splitList.forEachIndexed { idx, (displayS, fullLinkS) ->
                                val pattern = normalizePattern(displayS)
                                sentences.add(
                                    SentenceEntity(
                                        documentId = documentId,
                                        orderIndex = orderIndex++,
                                        paragraphIndex = paragraphIndex,
                                        pageNumber = page.pageNumber,
                                        text = displayS,
                                        spokenTextFullLinks = fullLinkS,
                                        normalizedPattern = pattern,
                                        isUserSkipped = pattern in userSkipPatterns,
                                        boundsJson = json.encodeToString(sentenceBoundsGroups[idx])
                                    )
                                )
                            }
                            paragraphIndex++
                        }
                    }
                }
                i = j
            }

            // Rule 11: Optional picture notice when page contains significant images
            if (page.hasPictures) {
                sentences.add(
                    SentenceEntity(
                        documentId = documentId,
                        orderIndex = orderIndex++,
                        paragraphIndex = paragraphIndex++,
                        pageNumber = page.pageNumber,
                        text = picturePlaceholderText,
                        spokenTextFullLinks = picturePlaceholderText,
                        normalizedPattern = normalizePattern(picturePlaceholderText),
                        isPicturePlaceholder = true,
                        boundsJson = "[]"
                    )
                )
            }
        }

        flushPendingCarry()

        val detectedLang = detectSimpleLanguageTag(
            sentences.asSequence()
                .filter { !it.isHeaderFooter && !it.isPageNumber && !it.isTablePlaceholder && !it.isPicturePlaceholder }
                .take(40)
                .joinToString(" ") { it.text }
        )

        return PreparedDocumentContent(
            sentences = sentences,
            headings = headings,
            detectedLanguageTag = detectedLang
        )
    }

    private fun detectRepeatingHeadersAndFooters(pages: List<PageRawContent>): Set<String> {
        if (pages.size < 3) return emptySet()
        val oddPagesCount = pages.count { it.pageNumber % 2 == 1 }
        val evenPagesCount = pages.count { it.pageNumber % 2 == 0 }

        val byParity = mutableMapOf<String, MutableList<Pair<Int, Float>>>()
        val byAll = mutableMapOf<String, MutableList<Pair<Int, Float>>>()

        for (page in pages) {
            val seenParityOnPage = mutableSetOf<String>()
            val seenAllOnPage = mutableSetOf<String>()
            for (line in page.lines) {
                val band = when {
                    line.top < 0.12f -> "T"
                    line.bottom > 0.88f -> "B"
                    else -> continue
                }
                val norm = normalizePattern(line.text)
                if (norm.isBlank()) continue
                val pKey = "${page.pageNumber % 2}|$band|$norm"
                val aKey = "ALL|$band|$norm"
                if (seenParityOnPage.add(pKey)) {
                    byParity.getOrPut(pKey) { mutableListOf() }.add(page.pageNumber to line.top)
                }
                if (seenAllOnPage.add(aKey)) {
                    byAll.getOrPut(aKey) { mutableListOf() }.add(page.pageNumber to line.top)
                }
            }
        }

        val result = mutableSetOf<String>()
        fun evaluate(map: Map<String, List<Pair<Int, Float>>>, totalForKey: (String) -> Int) {
            for ((key, occurrences) in map) {
                if (occurrences.size < 3) continue
                val total = totalForKey(key).coerceAtLeast(1)
                val ratio = occurrences.size.toFloat() / total.toFloat()
                if (ratio >= 0.40f) {
                    val ys = occurrences.map { it.second }.sorted()
                    val medianY = ys[ys.size / 2]
                    val nearSameY = ys.count { abs(it - medianY) <= 0.04f }
                    if (nearSameY >= 3 && nearSameY.toFloat() / total >= 0.40f) {
                        result.add(key)
                    }
                }
            }
        }

        evaluate(byParity) { key ->
            if (key.startsWith("1|")) oddPagesCount else evenPagesCount
        }
        evaluate(byAll) { pages.size }
        return result
    }

    private fun isPageNumberLine(trimmed: String): Boolean {
        if (trimmed.isBlank() || trimmed.length > 70) return false
        if (romanNumeralRegex.matches(trimmed) && trimmed.length <= 7) return true
        return pageNumberBandRegexes.any { it.matches(trimmed) }
    }

    private fun isLikelyHeading(
        line: RawLine,
        medianBodySize: Float,
        isTitlePage: Boolean,
        inTopBand: Boolean
    ): Boolean {
        val text = line.text.trim()
        if (text.length < 2 || text.length > 120) return false
        if (text.endsWith(".") && text.length > 55) return false
        val larger = line.fontSize >= medianBodySize * 1.15f
        val boldStandalone = line.isBold && text.length <= 90 && !text.endsWith(",") && !text.endsWith(";")
        if (isTitlePage && inTopBand && (larger || boldStandalone)) return true
        return larger || boldStandalone
    }

    /**
     * Rule 7: Detect 2-column or 3-column layouts by finding clear vertical gutters with aligned columns.
     * Reads full-width top lines, then Column 1 completely, Column 2 completely, (Column 3 if present), then full-width bottom.
     */
    private fun orderLinesByColumns(lines: List<RawLine>): List<RawLine> {
        if (lines.size < 8) return lines.sortedWith(compareBy<RawLine> { it.top }.thenBy { it.left })

        // First check 3-column layout (two gutters around ~0.34 and ~0.66)
        val threeColGutters = findThreeColumnGutters(lines)
        if (threeColGutters != null) {
            val (g1, g2) = threeColGutters
            val col1 = mutableListOf<RawLine>()
            val col2 = mutableListOf<RawLine>()
            val col3 = mutableListOf<RawLine>()
            val fullWidth = mutableListOf<RawLine>()

            for (line in lines) {
                when {
                    line.right <= g1 + 0.015f -> col1.add(line)
                    line.left >= g1 - 0.015f && line.right <= g2 + 0.015f -> col2.add(line)
                    line.left >= g2 - 0.015f -> col3.add(line)
                    else -> fullWidth.add(line)
                }
            }
            val firstColTop = (col1 + col2 + col3).minOfOrNull { it.top } ?: 0f
            val fullTop = fullWidth.filter { it.top <= firstColTop + 0.03f }.sortedBy { it.top }
            val fullBottom = fullWidth.filter { it.top > firstColTop + 0.03f }.sortedBy { it.top }
            return buildList {
                addAll(fullTop)
                addAll(col1.sortedBy { it.top })
                addAll(col2.sortedBy { it.top })
                addAll(col3.sortedBy { it.top })
                addAll(fullBottom)
            }
        }

        // Next check 2-column layout (single gutter near 0.42..0.58)
        var bestSplitX: Float? = null
        var bestBalanceScore = 0
        for (step in 42..58 step 2) {
            val splitX = step / 100f
            val leftCol = lines.filter { it.right <= splitX + 0.015f }
            val rightCol = lines.filter { it.left >= splitX - 0.015f }
            val crossing = lines.count { it.left < splitX - 0.02f && it.right > splitX + 0.02f }
            if (leftCol.size >= 4 && rightCol.size >= 4 && crossing <= max(2, lines.size / 10)) {
                val score = min(leftCol.size, rightCol.size)
                if (score > bestBalanceScore) {
                    bestBalanceScore = score
                    bestSplitX = splitX
                }
            }
        }

        if (bestSplitX == null) {
            return lines.sortedWith(compareBy<RawLine> { it.top }.thenBy { it.left })
        }

        val splitX = bestSplitX
        val fullWidthTop = mutableListOf<RawLine>()
        val leftCol = mutableListOf<RawLine>()
        val rightCol = mutableListOf<RawLine>()
        val fullWidthBottom = mutableListOf<RawLine>()

        val firstColTop = lines
            .filter { it.right <= splitX + 0.015f || it.left >= splitX - 0.015f }
            .minOfOrNull { it.top } ?: 0f

        for (line in lines) {
            when {
                line.right <= splitX + 0.015f -> leftCol.add(line)
                line.left >= splitX - 0.015f -> rightCol.add(line)
                line.top <= firstColTop + 0.03f -> fullWidthTop.add(line)
                else -> fullWidthBottom.add(line)
            }
        }

        return buildList {
            addAll(fullWidthTop.sortedBy { it.top })
            addAll(leftCol.sortedBy { it.top })
            addAll(rightCol.sortedBy { it.top })
            addAll(fullWidthBottom.sortedBy { it.top })
        }
    }

    private fun findThreeColumnGutters(lines: List<RawLine>): Pair<Float, Float>? {
        if (lines.size < 12) return null
        val g1Candidates = listOf(0.32f, 0.34f, 0.36f)
        val g2Candidates = listOf(0.64f, 0.66f, 0.68f)
        for (g1 in g1Candidates) {
            for (g2 in g2Candidates) {
                val c1 = lines.count { it.right <= g1 + 0.015f }
                val c2 = lines.count { it.left >= g1 - 0.015f && it.right <= g2 + 0.015f }
                val c3 = lines.count { it.left >= g2 - 0.015f }
                val crossing = lines.size - (c1 + c2 + c3)
                if (c1 >= 3 && c2 >= 3 && c3 >= 3 && crossing <= max(2, lines.size / 12)) {
                    return g1 to g2
                }
            }
        }
        return null
    }

    /**
     * Rule 10: Detect grid of aligned short cells (3+ consecutive rows with 3+ columns or 4+ rows of 2-column key-value grid).
     */
    private fun detectTableLineIndices(lines: List<RawLine>): Set<Int> {
        val result = mutableSetOf<Int>()
        val rowIsWideTableCandidate = lines.map { line ->
            if (line.pieces.size >= 3) {
                val sortedPieces = line.pieces.sortedBy { it.left }
                var columnGaps = 0
                for (k in 0 until sortedPieces.lastIndex) {
                    val gap = sortedPieces[k + 1].left - sortedPieces[k].right
                    if (gap > 0.035f) columnGaps++
                }
                columnGaps >= 2 && line.text.length < 115
            } else {
                Regex("\\s{3,}").findAll(line.text.trim()).count() >= 2 && line.text.length < 115
            }
        }

        var idx = 0
        while (idx < rowIsWideTableCandidate.size) {
            if (rowIsWideTableCandidate[idx]) {
                var end = idx
                while (end < rowIsWideTableCandidate.size && rowIsWideTableCandidate[end]) end++
                if (end - idx >= 3) {
                    for (k in idx until end) result.add(k)
                }
                idx = end
            } else {
                idx++
            }
        }

        // Also catch compact 2-column numeric/short-cell tables (>= 4 consecutive rows with a wide gap > 0.09)
        val rowIsTwoColTable = lines.map { line ->
            if (line.pieces.size >= 2 && line.text.length < 75) {
                val sortedPieces = line.pieces.sortedBy { it.left }
                val maxGap = (0 until sortedPieces.lastIndex).maxOfOrNull { k ->
                    sortedPieces[k + 1].left - sortedPieces[k].right
                } ?: 0f
                maxGap > 0.09f
            } else {
                false
            }
        }
        idx = 0
        while (idx < rowIsTwoColTable.size) {
            if (rowIsTwoColTable[idx] && idx !in result) {
                var end = idx
                while (end < rowIsTwoColTable.size && rowIsTwoColTable[end]) end++
                if (end - idx >= 4) {
                    for (k in idx until end) result.add(k)
                }
                idx = end
            } else {
                idx++
            }
        }

        return result
    }

    private fun joinLinesWithHyphens(lines: List<String>): String {
        val sb = StringBuilder()
        for (raw in lines) {
            val part = raw.trim()
            if (part.isEmpty()) continue
            if (sb.isEmpty()) {
                sb.append(part)
            } else if (endsWithLineBreakHyphen(sb) && part.first().isLowerCase()) {
                sb.deleteCharAt(sb.length - 1)
                sb.append(part)
            } else {
                sb.append(' ').append(part)
            }
        }
        return sb.toString()
    }

    private fun endsWithLineBreakHyphen(sb: CharSequence): Boolean {
        if (sb.isEmpty()) return false
        val last = sb[sb.length - 1]
        if (last != '-' && last != '\u00AD' && last != '\u2010') return false
        if (sb.length >= 2 && sb[sb.length - 2].isWhitespace()) return false
        return true
    }

    private fun joinCrossPageText(first: String, second: String): String {
        val a = first.trim()
        val b = second.trim()
        return if (endsWithLineBreakHyphen(a) && b.firstOrNull()?.isLowerCase() == true) {
            a.dropLast(1) + b
        } else {
            "$a $b"
        }
    }

    /**
     * Rule 12: Replace web links with "link" (or preserve for fullLinks), remove emoji & decorative symbols,
     * clean dotted TOC leaders, and normalize common symbols (% -> percent, & -> and, currency).
     */
    fun cleanSymbolsAndLinks(raw: String, fullLinks: Boolean): String {
        var text = raw.replace('\u00A0', ' ')
            .replace("\u00AD", "")
            .replace("ﬁ", "fi")
            .replace("ﬂ", "fl")
            .replace("ﬀ", "ff")
            .replace("ﬃ", "ffi")
            .replace("ﬄ", "ffl")

        if (!fullLinks) {
            text = urlRegex.replace(text, "link")
        }

        text = dottedLeaderRegex.replace(text, " ")
        text = emojiAndSymbolRegex.replace(text, " ")
        text = text.replace(Regex("[•▪▫◦‣⁃●○■□◆◇★☆➤➣➢→⇒←↑↓═─━│┃┌┐└┘├┤┬┴┼©®™]+"), " ")
        text = text.replace(Regex("(\\d+(?:[.,]\\d+)?)\\s*%"), "$1 percent")
        text = text.replace(Regex("\\s+&\\s+"), " and ")
        text = text.replace(Regex("\\$(\\d+(?:,\\d{3})*(?:\\.\\d+)?)"), "$1 dollars")
        text = text.replace(Regex("€(\\d+(?:,\\d{3})*(?:\\.\\d+)?)"), "$1 euros")
        text = text.replace(Regex("£(\\d+(?:,\\d{3})*(?:\\.\\d+)?)"), "$1 pounds")
        text = text.replace(Regex("₦(\\d+(?:,\\d{3})*(?:\\.\\d+)?)"), "$1 naira")
        text = text.replace(Regex("¥(\\d+(?:,\\d{3})*(?:\\.\\d+)?)"), "$1 yen")
        text = text.replace(Regex("₹(\\d+(?:,\\d{3})*(?:\\.\\d+)?)"), "$1 rupees")
        text = text.replace(Regex("\\s+"), " ").trim()
        return text
    }

    /**
     * Rule 13: Careful sentence splitter that respects abbreviations, decimals, and initials,
     * keeping every chunk safely under 3,500 characters.
     */
    fun splitIntoSentences(displayText: String, fullLinksText: String): List<Pair<String, String>> {
        val displaySentences = splitSingleText(displayText)
        val fullSentences = if (displayText == fullLinksText) displaySentences else splitSingleText(fullLinksText)
        return displaySentences.mapIndexed { idx, s ->
            s to (fullSentences.getOrNull(idx) ?: s)
        }.filter { it.first.isNotBlank() }
    }

    private fun splitSingleText(input: String): List<String> {
        val clean = input.trim()
        if (clean.isEmpty()) return emptyList()

        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0

        while (i < clean.length) {
            val ch = clean[i]
            current.append(ch)

            val isTerminator = ch == '.' || ch == '!' || ch == '?'
            if (isTerminator) {
                while (i + 1 < clean.length && clean[i + 1] in charArrayOf('"', '”', '\'', '’', ')', ']')) {
                    i++
                    current.append(clean[i])
                }

                val atEnd = i + 1 >= clean.length
                val nextIsSpace = !atEnd && clean[i + 1].isWhitespace()
                val shouldSplit = when {
                    atEnd -> true
                    !nextIsSpace -> false
                    ch == '!' || ch == '?' -> true
                    else -> !isNonSplittingPeriod(current.toString(), clean, i)
                }

                if (shouldSplit) {
                    val piece = current.toString().trim()
                    if (piece.isNotEmpty()) {
                        appendWithChunkLimit(result, piece)
                    }
                    current.clear()
                }
            }
            i++
        }

        val remainder = current.toString().trim()
        if (remainder.isNotEmpty()) {
            appendWithChunkLimit(result, remainder)
        }
        return result
    }

    private fun isNonSplittingPeriod(soFar: String, fullText: String, periodIndex: Int): Boolean {
        val trimmed = soFar.trimEnd('"', '”', '\'', '’', ')', ']')
        val lastToken = trimmed.substringAfterLast(' ').lowercase()
        if (lastToken in abbreviations) return true
        // Single-letter initial like "J." or "A."
        if (lastToken.length == 2 && lastToken[0].isLetter() && lastToken[1] == '.') return true
        // Decimal number like 3.14
        if (periodIndex > 0 && periodIndex + 1 < fullText.length &&
            fullText[periodIndex - 1].isDigit() && fullText[periodIndex + 1].isDigit()
        ) return true
        // Ellipsis "..."
        if (trimmed.endsWith("..")) return true
        return false
    }

    private fun appendWithChunkLimit(target: MutableList<String>, text: String, maxLen: Int = 3400) {
        if (text.length <= maxLen) {
            target.add(text)
            return
        }
        var start = 0
        while (start < text.length) {
            val end = min(start + maxLen, text.length)
            if (end == text.length) {
                target.add(text.substring(start).trim())
                break
            }
            val splitAt = text.lastIndexOf(' ', end).takeIf { it > start + 200 } ?: end
            target.add(text.substring(start, splitAt).trim())
            start = splitAt + 1
        }
    }

    /**
     * Proportional character-weighted bounding box distribution so longer sentences receive
     * proportionally more line boxes on Page View.
     */
    private fun distributeBoundsByLength(
        paraBounds: List<RectBox>,
        sentenceTexts: List<String>
    ): List<List<RectBox>> {
        val count = sentenceTexts.size
        if (count <= 0) return emptyList()
        if (paraBounds.isEmpty()) return List(count) { emptyList() }
        if (count == 1) return listOf(paraBounds)

        val totalChars = sentenceTexts.sumOf { it.length.coerceAtLeast(1) }.toFloat()
        var runningChars = 0f
        return sentenceTexts.map { text ->
            val startFrac = runningChars / totalChars
            runningChars += text.length.coerceAtLeast(1)
            val endFrac = runningChars / totalChars
            val startIdx = (startFrac * paraBounds.size).toInt().coerceIn(0, paraBounds.lastIndex)
            val endIdx = ((endFrac * paraBounds.size).toInt() + 1).coerceIn(startIdx + 1, paraBounds.size)
            paraBounds.subList(startIdx, endIdx)
        }
    }

    private fun String.endsWithAny(vararg chars: Char): Boolean {
        val last = lastOrNull() ?: return false
        return chars.any { it == last }
    }

    private fun detectSimpleLanguageTag(sample: String): String? {
        if (sample.length < 30) return null
        val lower = " ${sample.lowercase()} "
        val scores = mapOf(
            "en" to listOf(" the ", " and ", " of ", " to ", " in ", " is ", " that ", " for ").count { it in lower },
            "fr" to listOf(" le ", " la ", " les ", " des ", " est ", " dans ", " pour ", " avec ").count { it in lower },
            "es" to listOf(" el ", " la ", " los ", " las ", " que ", " para ", " con ", " una ").count { it in lower },
            "de" to listOf(" der ", " die ", " das ", " und ", " ist ", " mit ", " für ", " nicht ").count { it in lower },
            "pt" to listOf(" que ", " para ", " com ", " uma ", " não ", " por ", " dos ", " das ").count { it in lower }
        )
        val best = scores.maxByOrNull { it.value }
        return if (best != null && best.value >= 3) best.key else null
    }
}
