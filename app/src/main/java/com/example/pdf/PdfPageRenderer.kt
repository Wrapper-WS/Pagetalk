package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class PdfPageRenderer(private val context: Context) {

    private val mutex = Mutex()
    private var currentFilePath: String? = null
    private var tempSessionFile: File? = null
    private var parcelFileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    private val bitmapCache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    suspend fun open(filePath: String, password: String? = null): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (currentFilePath == filePath && renderer != null) {
                return@withLock renderer!!.pageCount
            }
            closeLocked()

            val sourceFile = File(filePath)
            if (!sourceFile.exists()) return@withLock 0

            val fileToRender = if (!password.isNullOrEmpty()) {
                // Decrypt to an ephemeral session file (password is never persisted)
                val tmp = File(context.cacheDir, "view_session_${System.nanoTime()}.pdf")
                PDDocument.load(sourceFile, password).use { pdDoc ->
                    pdDoc.isAllSecurityToBeRemoved = true
                    pdDoc.save(tmp)
                }
                tempSessionFile = tmp
                tmp
            } else {
                sourceFile
            }

            parcelFileDescriptor = ParcelFileDescriptor.open(fileToRender, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(parcelFileDescriptor!!)
            currentFilePath = filePath
            renderer!!.pageCount
        }
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int = 1080
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "${currentFilePath}_${pageIndex}_$targetWidthPx"
        bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }

        mutex.withLock {
            val r = renderer ?: return@withLock null
            if (pageIndex < 0 || pageIndex >= r.pageCount) return@withLock null
            val page = r.openPage(pageIndex)
            try {
                val safeWidth = targetWidthPx.coerceIn(360, 2200)
                val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val safeHeight = (safeWidth * aspect).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmapCache.put(cacheKey, bmp)
                bmp
            } finally {
                page.close()
            }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeLocked()
        }
    }

    private fun closeLocked() {
        bitmapCache.evictAll()
        runCatching { renderer?.close() }
        runCatching { parcelFileDescriptor?.close() }
        runCatching { tempSessionFile?.delete() }
        renderer = null
        parcelFileDescriptor = null
        tempSessionFile = null
        currentFilePath = null
    }
}
