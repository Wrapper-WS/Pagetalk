package com.example

import android.app.Application
import com.example.audio.SpeechPlaybackController
import com.example.data.db.PagetalkDatabase
import com.example.data.prefs.SettingsRepository
import com.example.data.repository.DocumentRepository
import com.example.pdf.PdfDocumentProcessor
import com.example.pdf.PdfPageRenderer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PagetalkApplication : Application() {

    lateinit var database: PagetalkDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var documentRepository: DocumentRepository
        private set
    lateinit var pdfProcessor: PdfDocumentProcessor
        private set
    lateinit var pdfPageRenderer: PdfPageRenderer
        private set
    lateinit var playbackController: SpeechPlaybackController
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)

        database = PagetalkDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        documentRepository = DocumentRepository(this, database)
        pdfProcessor = PdfDocumentProcessor(this, database)
        pdfPageRenderer = PdfPageRenderer(this)
        playbackController = SpeechPlaybackController(this, documentRepository)

        appScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                playbackController.applySettings(settings)
            }
        }
    }
}
