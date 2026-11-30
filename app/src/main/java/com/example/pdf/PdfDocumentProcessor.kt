package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.db.DocumentEntity
import com.example.data.db.PagetalkDatabase
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

sealed interface PreparationUpdate {
    data class Progress(
        val processedPages: Int,
        val totalPages: Int,
        val isScanned: Boolean,
        val readyToListen: Boolean
    ) : PreparationUpdate

    data class Completed(val totalSentences: Int, val isScanned: Boolean) : PreparationUpdate
    data class Failed(val message: String) : PreparationUpdate
}

class PdfDocumentProcessor(
    private val context: Context,
    private val database: PagetalkDatabase
) {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Progressive PDF preparation:
     * 1. Processes pages 1..3 immediately so the first sentence is speakable within ~1–3 seconds.
     * 2. Continues preparing remaining pages quietly in the background without freezing UI.
     * 3. Falls back automatically to bundled on-device ML Kit Text Recognition for scanned pages (Rule 15).
     */
    suspend fun prepareDocument(
        doc: DocumentEntity,
        password: String? = null,
        onProgress: (PreparationUpdate) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val file = File(doc.storedFilePath)
        if (!file.exists()) {
            onProgress(PreparationUpdate.Failed("This PDF could not be opened. It may be damaged."))
            return@withContext
        }

        val userSkipPatterns: Set<String> = runCatching {
            json.decodeFromString<List<String>>(doc.customSkipPatternsJson).toSet()
        }.getOrDefault(emptySet())

        var pdDocument: PDDocument? = null
        var tempDecryptedFile: File? = null
        var pfd: ParcelFileDescriptor? = null
        var pdfRenderer: PdfRenderer? = null
        var textRecognizer: com.google.mlkit.vision.text.TextRecognizer? = null

        try {
            pdDocument = if (password != null) {
                PDDocument.load(file, password)
            } else {
                PDDocument.load(file)
            }

            val totalPages = pdDocument.numberOfPages
            if (totalPages <= 0) {
                onProgress(PreparationUpdate.Failed("This PDF could not be opened. It may be damaged."))
                return@withContext
            }

            // Prepare PdfRenderer lazily only if a scanned page is encountered
            fun getRenderer(): PdfRenderer? {
                if (pdfRenderer != null) return pdfRenderer
                return runCatching {
                    val renderFile = if (pdDocument.isEncrypted) {
                        val tmp = File(context.cacheDir, "scan_tmp_${doc.id}.pdf")
                        pdDocument.isAllSecurityToBeRemoved = true
                        pdDocument.save(tmp)
                        tempDecryptedFile = tmp
                        tmp
                    } else {
                        file
                    }
                    pfd = ParcelFileDescriptor.open(renderFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    pdfRenderer = PdfRenderer(pfd!!)
                    pdfRenderer
                }.getOrNull()
            }

            // Reuse one bundled on-device ML Kit recognizer across all scanned pages
            fun getRecognizer(): com.google.mlkit.vision.text.TextRecognizer {
                textRecognizer?.let { return it }
                return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also {
                    textRecognizer = it
                }
            }

            val allRawPages = mutableListOf<PageRawContent>()
            var anyScanned = false

            // Phase A: Process first 3 pages immediately for fast start (or flush after page 1 if scanned)
            val fastBatchEnd = min(3, totalPages)
            for (pageIndex in 0 until fastBatchEnd) {
                if (!currentCoroutineContext().isActive) return@withContext
                val rawPage = extractSinglePage(
                    document = pdDocument,
                    pageIndex = pageIndex,
                    rendererProvider = ::getRenderer,
                    recognizerProvider = ::getRecognizer,
                    onScannedDetected = {
                        if (!anyScanned) {
                            anyScanned = true
                            onProgress(
                                PreparationUpdate.Progress(
                                    processedPages = pageIndex,
                                    totalPages = totalPages,
                                    isScanned = true,
                                    readyToListen = allRawPages.isNotEmpty()
                                )
                            )
                        }
                    }
                )
                if (rawPage.isScannedPage) anyScanned = true
                allRawPages.add(rawPage)

                // For scanned PDFs, save right after page 1 finishes so user can listen immediately
                if (anyScanned && pageIndex == 0 && totalPages > 1) {
                    savePreparedSnapshot(
                        docId = doc.id,
                        rawPages = allRawPages,
                        userSkipPatterns = userSkipPatterns,
                        processedPages = 1,
                        totalPages = totalPages,
                        isDone = false,
                        isScanned = true
                    )
                    onProgress(
                        PreparationUpdate.Progress(
                            processedPages = 1,
                            totalPages = totalPages,
                            isScanned = true,
                            readyToListen = true
                        )
                    )
                }
            }

            savePreparedSnapshot(
                docId = doc.id,
                rawPages = allRawPages,
                userSkipPatterns = userSkipPatterns,
                processedPages = fastBatchEnd,
                totalPages = totalPages,
                isDone = fastBatchEnd >= totalPages,
                isScanned = anyScanned
            )

            onProgress(
                PreparationUpdate.Progress(
                    processedPages = fastBatchEnd,
                    totalPages = totalPages,
                    isScanned = anyScanned,
                    readyToListen = true
                )
            )

            if (fastBatchEnd >= totalPages) {
                val count = database.sentenceDao().getForDocument(doc.id).size
                onProgress(PreparationUpdate.Completed(count, anyScanned))
                return@withContext
            }

            // Phase B: Quietly process remaining pages sequentially in background chunks
            for (pageIndex in fastBatchEnd until totalPages) {
                if (!currentCoroutineContext().isActive) return@withContext
                val rawPage = extractSinglePage(
                    document = pdDocument,
                    pageIndex = pageIndex,
                    rendererProvider = ::getRenderer,
                    recognizerProvider = ::getRecognizer,
                    onScannedDetected = {
                        if (!anyScanned) {
                            anyScanned = true
                            onProgress(
                                PreparationUpdate.Progress(
                                    processedPages = pageIndex,
                                    totalPages = totalPages,
                                    isScanned = true,
                                    readyToListen = true
                                )
                            )
                        }
                    }
                )
                if (rawPage.isScannedPage) anyScanned = true
                allRawPages.add(rawPage)

                val flushEvery = if (anyScanned) 2 else 15
                val processed = pageIndex + 1
                if (processed % flushEvery == 0 || processed == totalPages) {
                    val isDone = processed == totalPages
                    savePreparedSnapshot(
                        docId = doc.id,
                        rawPages = allRawPages,
                        userSkipPatterns = userSkipPatterns,
                        processedPages = processed,
                        totalPages = totalPages,
                        isDone = isDone,
                        isScanned = anyScanned
                    )
                    onProgress(
                        PreparationUpdate.Progress(
                            processedPages = processed,
                            totalPages = totalPages,
                            isScanned = anyScanned,
                            readyToListen = true
                        )
                    )
                }
            }

            val finalCount = database.sentenceDao().getForDocument(doc.id).size
            onProgress(PreparationUpdate.Completed(finalCount, anyScanned))
        } catch (t: Throwable) {
            onProgress(PreparationUpdate.Failed("This PDF could not be opened. It may be damaged."))
        } finally {
            runCatching { textRecognizer?.close() }
            runCatching { pdfRenderer?.close() }
            runCatching { pfd?.close() }
            runCatching { pdDocument?.close() }
            runCatching { tempDecryptedFile?.delete() }
        }
    }

    private suspend fun savePreparedSnapshot(
        docId: Long,
        rawPages: List<PageRawContent>,
        userSkipPatterns: Set<String>,
        processedPages: Int,
        totalPages: Int,
        isDone: Boolean,
        isScanned: Boolean
    ) {
        val prepared = TextCleaningPipeline.process(
            documentId = docId,
            pages = rawPages,
            userSkipPatterns = userSkipPatterns
        )
        database.runInTransaction {
            kotlinx.coroutines.runBlocking {
                database.sentenceDao().deleteForDocument(docId)
                database.headingDao().deleteForDocument(docId)
                if (prepared.sentences.isNotEmpty()) {
                    database.sentenceDao().insertAll(prepared.sentences)
                }
                if (prepared.headings.isNotEmpty()) {
                    database.headingDao().insertAll(prepared.headings)
                }
                database.documentDao().updatePreparationState(
                    id = docId,
                    processedPages = processedPages.coerceAtMost(totalPages),
                    totalSentences = prepared.sentences.size,
                    isPrepared = isDone,
                    isScanned = isScanned,
                    languageTag = prepared.detectedLanguageTag
                )
            }
        }
    }

    private suspend fun extractSinglePage(
        document: PDDocument,
        pageIndex: Int,
        rendererProvider: () -> PdfRenderer?,
        recognizerProvider: () -> com.google.mlkit.vision.text.TextRecognizer,
        onScannedDetected: () -> Unit
    ): PageRawContent {
        val pdPage = document.getPage(pageIndex)
        val hasPictures = pageContainsSignificantImage(pdPage)

        val stripper = PositionedTextStripper(pageIndex, pdPage)
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        stripper.getText(document)

        val lines = stripper.buildLines()
        val realCharCount = lines.sumOf { it.text.count { ch -> ch.isLetterOrDigit() } }

        // Rule 15: If a page has no selectable text layer, treat as scanned and run bundled ML Kit recognition
        if (realCharCount < 12) {
            onScannedDetected()
            val renderer = rendererProvider()
            if (renderer != null && pageIndex < renderer.pageCount) {
                val scannedLines = recognizeScannedPage(renderer, pageIndex, recognizerProvider())
                if (scannedLines.isNotEmpty()) {
                    return PageRawContent(
                        pageNumber = pageIndex,
                        lines = scannedLines,
                        hasPictures = false,
                        isScannedPage = true
                    )
                }
            }
        }

        return PageRawContent(
            pageNumber = pageIndex,
            lines = lines,
            hasPictures = hasPictures,
            isScannedPage = false
        )
    }

    private fun pageContainsSignificantImage(page: PDPage): Boolean {
        return runCatching {
            val resources = page.resources ?: return false
            for (name in resources.xObjectNames) {
                val xObj = resources.getXObject(name)
                if (xObj is PDImageXObject && xObj.width >= 120 && xObj.height >= 120) {
                    return true
                }
            }
            false
        }.getOrDefault(false)
    }

    private suspend fun recognizeScannedPage(
        renderer: PdfRenderer,
        pageIndex: Int,
        recognizer: com.google.mlkit.vision.text.TextRecognizer
    ): List<RawLine> {
        val bitmap: Bitmap = runCatching {
            val page = renderer.openPage(pageIndex)
            try {
                val targetWidth = min(1400, max(900, page.width * 2))
                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            } finally {
                page.close()
            }
        }.getOrNull() ?: return emptyList()

        return try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
            if (visionText == null) return emptyList()

            val w = bitmap.width.toFloat().coerceAtLeast(1f)
            val h = bitmap.height.toFloat().coerceAtLeast(1f)
            val lines = mutableListOf<RawLine>()

            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val box = line.boundingBox ?: continue
                    val lineText = line.text.trim()
                    if (lineText.isEmpty()) continue
                    val left = (box.left / w).coerceIn(0f, 1f)
                    val top = (box.top / h).coerceIn(0f, 1f)
                    val right = (box.right / w).coerceIn(0f, 1f)
                    val bottom = (box.bottom / h).coerceIn(0f, 1f)
                    val approxFontSize = ((box.height().toFloat() / h) * 792f).coerceIn(7f, 48f)

                    val pieces = line.elements.mapNotNull { elem ->
                        val eb = elem.boundingBox ?: return@mapNotNull null
                        PositionedPiece(
                            text = elem.text,
                            left = (eb.left / w).coerceIn(0f, 1f),
                            top = (eb.top / h).coerceIn(0f, 1f),
                            right = (eb.right / w).coerceIn(0f, 1f),
                            bottom = (eb.bottom / h).coerceIn(0f, 1f),
                            fontSize = approxFontSize,
                            isBold = false
                        )
                    }

                    lines.add(
                        RawLine(
                            pageNumber = pageIndex,
                            text = lineText,
                            left = left,
                            top = top,
                            right = right,
                            bottom = bottom,
                            fontSize = approxFontSize,
                            isBold = false,
                            pieces = pieces
                        )
                    )
                }
            }
            lines.sortedWith(compareBy<RawLine> { it.top }.thenBy { it.left })
        } finally {
            bitmap.recycle()
        }
    }
}

/**
 * Custom PDFBox-Android text stripper recording words, page number, normalized coordinates
 * within the visible crop box, font size, bold status, and filtering sideways rotated text (Rule 1).
 */
private class PositionedTextStripper(
    private val pageIndex: Int,
    page: PDPage
) : PDFTextStripper() {

    private val cropBox = page.cropBox ?: page.mediaBox
    private val pageWidth = (cropBox?.width ?: 612f).coerceAtLeast(1f)
    private val pageHeight = (cropBox?.height ?: 792f).coerceAtLeast(1f)
    private val collectedPieces = mutableListOf<PositionedPiece>()

    init {
        sortByPosition = true
    }

    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
        if (text.isNullOrBlank() || textPositions.isNullOrEmpty()) return

        // Group textPositions into word-level pieces, filtering rotated or out-of-crop glyphs (Rule 1)
        val wordChars = StringBuilder()
        var wLeft = Float.MAX_VALUE
        var wTop = Float.MAX_VALUE
        var wRight = 0f
        var wBottom = 0f
        var maxFontSize = 0f
        var boldCount = 0
        var charCount = 0

        fun flushWord() {
            val str = wordChars.toString().trim()
            if (str.isNotEmpty() && wLeft < wRight && wTop < wBottom) {
                val nLeft = (wLeft / pageWidth).coerceIn(0f, 1f)
                val nRight = (wRight / pageWidth).coerceIn(0f, 1f)
                val nTop = (wTop / pageHeight).coerceIn(0f, 1f)
                val nBottom = (wBottom / pageHeight).coerceIn(0f, 1f)
                collectedPieces.add(
                    PositionedPiece(
                        text = str,
                        left = nLeft,
                        top = nTop,
                        right = nRight,
                        bottom = nBottom,
                        fontSize = maxFontSize,
                        isBold = charCount > 0 && boldCount >= (charCount + 1) / 2
                    )
                )
            }
            wordChars.clear()
            wLeft = Float.MAX_VALUE
            wTop = Float.MAX_VALUE
            wRight = 0f
            wBottom = 0f
            maxFontSize = 0f
            boldCount = 0
            charCount = 0
        }

        var prevEndX = -1f
        for (tp in textPositions) {
            // Rule 1: ignore text rotated sideways (dir == 90 or 270)
            val dir = tp.dir
            if (abs(dir - 90f) < 15f || abs(dir - 270f) < 15f) continue

            val x = tp.xDirAdj
            val y = tp.yDirAdj
            val h = max(tp.heightDir, tp.fontSizeInPt).coerceAtLeast(4f)
            val w = tp.widthDirAdj.coerceAtLeast(1f)
            val top = y - h
            val bottom = y

            // Rule 1: outside crop box visible area
            if (x + w < 0f || x > pageWidth || bottom < 0f || top > pageHeight) continue

            val unicode = tp.unicode ?: continue
            val isSpace = unicode.isBlank()
            val bigHorizontalGap = prevEndX >= 0f && (x - prevEndX) > max(tp.widthOfSpace * 0.6f, 2.5f)

            if (isSpace || bigHorizontalGap) {
                flushWord()
                if (isSpace) {
                    prevEndX = x + w
                    continue
                }
            }

            wordChars.append(unicode)
            wLeft = min(wLeft, x)
            wTop = min(wTop, top)
            wRight = max(wRight, x + w)
            wBottom = max(wBottom, bottom)
            maxFontSize = max(maxFontSize, tp.fontSizeInPt)

            val fontName = tp.font?.name?.lowercase().orEmpty()
            val fontWeight = tp.font?.fontDescriptor?.fontWeight ?: 0f
            if ("bold" in fontName || "heavy" in fontName || "black" in fontName ||
                "demi" in fontName || "semibold" in fontName || fontWeight >= 600f
            ) {
                boldCount++
            }
            charCount++
            prevEndX = x + w
        }
        flushWord()
    }

    fun buildLines(): List<RawLine> {
        if (collectedPieces.isEmpty()) return emptyList()
        val sorted = collectedPieces.sortedWith(compareBy<PositionedPiece> { it.top }.thenBy { it.left })
        val lineGroups = mutableListOf<MutableList<PositionedPiece>>()

        for (piece in sorted) {
            val pieceMidY = (piece.top + piece.bottom) / 2f
            val pieceHeight = (piece.bottom - piece.top).coerceAtLeast(0.008f)
            val matchingGroup = lineGroups.lastOrNull { group ->
                val ref = group.first()
                val refMidY = (ref.top + ref.bottom) / 2f
                val refHeight = (ref.bottom - ref.top).coerceAtLeast(0.008f)
                abs(pieceMidY - refMidY) <= max(pieceHeight, refHeight) * 0.65f
            }
            if (matchingGroup != null) {
                matchingGroup.add(piece)
            } else {
                lineGroups.add(mutableListOf(piece))
            }
        }

        return lineGroups.mapNotNull { group ->
            val ordered = group.sortedBy { it.left }
            val text = ordered.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
            if (text.isEmpty()) return@mapNotNull null
            val avgFontSize = ordered.map { it.fontSize }.filter { it > 0f }.average().toFloat()
            val boldRatio = ordered.count { it.isBold }.toFloat() / ordered.size.toFloat()
            RawLine(
                pageNumber = pageIndex,
                text = text,
                left = ordered.minOf { it.left },
                top = ordered.minOf { it.top },
                right = ordered.maxOf { it.right },
                bottom = ordered.maxOf { it.bottom },
                fontSize = if (avgFontSize.isNaN()) 11f else avgFontSize,
                isBold = boldRatio >= 0.6f,
                pieces = ordered
            )
        }
    }
}
