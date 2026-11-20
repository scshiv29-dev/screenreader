package com.readerh.app.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.readerh.app.ReaderApplication
import com.readerh.app.core.DocumentFormat
import com.readerh.app.core.DocumentManifest
import com.readerh.app.core.LibraryKind
import com.readerh.app.data.Bookmark
import com.readerh.app.data.LibraryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OpenDocument(val item: LibraryItem, val manifest: DocumentManifest, val source: PageSource?)
data class ReadingPosition(val page: Int, val chapter: Int, val chapterPages: Int)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as ReaderApplication
    val document = MutableStateFlow<OpenDocument?>(null)
    val error = MutableStateFlow<String?>(null)
    private val positions = Channel<ReadingPosition>(Channel.CONFLATED)
    private var loading = false

    init {
        viewModelScope.launch {
            for (position in positions) {
                val item = document.value?.item ?: continue
                val progress = if (item.format == "EPUB")
                    ((position.chapter + (position.page + 1).toFloat() / position.chapterPages.coerceAtLeast(1)) / item.pageCount).coerceIn(0f, 1f)
                else if (item.pageCount <= 1) 1f else position.page.toFloat() / (item.pageCount - 1)
                app.repository.dao.savePosition(item.id, position.page, position.chapter, position.chapterPages, progress, System.currentTimeMillis())
            }
        }
    }

    fun open(id: String) {
        if (loading || document.value != null) return
        loading = true
        viewModelScope.launch {
            try {
                document.value = withContext(Dispatchers.IO) {
                    val item = app.repository.dao.get(id) ?: error("This document is no longer in your library.")
                    if (item.library == LibraryKind.PRIVATE.name && !app.privateAccess.isUnlocked()) error("Unlock your private library to open this document.")
                    val manifest = app.repository.manifest(item)
                    val source = when (DocumentFormat.valueOf(item.format)) {
                        DocumentFormat.PDF -> PdfPageSource(app.repository.sourceFile(item))
                        DocumentFormat.ARCHIVE -> ArchivePageSource(app.repository.sourceFile(item), manifest.gallery ?: error("The page manifest is missing."))
                        DocumentFormat.EPUB -> null
                    }
                    OpenDocument(item, manifest, source)
                }
            } catch (failure: Exception) { error.value = failure.message ?: "This document could not be opened." }
            finally { loading = false }
        }
    }

    fun position(page: Int, chapter: Int = 0, chapterPages: Int = 1) { if (page >= 0) positions.trySend(ReadingPosition(page, chapter, chapterPages)) }
    fun toggleBookmark(page: Int, chapter: Int, exists: Boolean) {
        val item = document.value?.item ?: return
        viewModelScope.launch {
            if (exists) app.repository.dao.removeBookmark(item.id, chapter, page)
            else app.repository.dao.addBookmark(Bookmark(item.id, chapter, page, if (item.format == "EPUB") "Chapter ${chapter + 1} · Page ${page + 1}" else "Page ${page + 1}"))
        }
    }

    override fun onCleared() {
        document.value?.source?.let { source -> Thread { runCatching { source.close() } }.start() }
        positions.close()
        super.onCleared()
    }
}
