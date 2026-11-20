package com.readerh.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.readerh.app.ReaderApplication
import com.readerh.app.core.LibraryKind
import com.readerh.app.data.LibraryItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ImportStatus(val library: LibraryKind, val phase: String, val current: Int, val total: Int)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as ReaderApplication
    val kind = MutableStateFlow(LibraryKind.BOOKS)
    val unlockRequested = MutableStateFlow(false)
    val importStatus = MutableStateFlow<ImportStatus?>(null)
    val message = MutableStateFlow<String?>(null)
    private var pendingImports: List<Uri> = emptyList()
    val items = combine(kind, app.privateAccess.unlocked) { selected, unlocked ->
        if (selected == LibraryKind.PRIVATE && !unlocked) LibraryKind.BOOKS else selected
    }.flatMapLatest { app.repository.dao.observeLibrary(it.name) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            app.privateAccess.unlocked.collect { unlocked ->
                if (!unlocked) kind.value = LibraryKind.BOOKS
            }
        }
    }

    fun requestPrivate() { unlockRequested.value = true }
    fun dismissUnlock() { unlockRequested.value = false; pendingImports = emptyList() }
    fun unlocked() {
        if (!app.privateAccess.isUnlocked()) return
        unlockRequested.value = false
        kind.value = LibraryKind.PRIVATE
        val pending = pendingImports
        pendingImports = emptyList()
        if (pending.isNotEmpty()) import(pending, LibraryKind.PRIVATE)
    }

    fun import(uris: List<Uri>, destination: LibraryKind) {
        if (uris.isEmpty()) return
        if (destination == LibraryKind.PRIVATE && !app.privateAccess.isUnlocked()) {
            pendingImports = uris
            requestPrivate()
            return
        }
        if (importStatus.value != null) { message.value = "An import is already running."; return }
        viewModelScope.launch {
            var imported = 0
            var failures = 0
            var lastError = ""
            uris.forEachIndexed { index, uri ->
                importStatus.value = ImportStatus(destination, "Opening document", index + 1, uris.size)
                try {
                    app.repository.import(uri, destination) { phase -> importStatus.value = ImportStatus(destination, phase, index + 1, uris.size) }
                    imported++
                } catch (error: Exception) {
                    failures++
                    lastError = error.message ?: "This document could not be imported."
                }
            }
            importStatus.value = null
            message.value = if (destination == LibraryKind.PRIVATE && !app.privateAccess.isUnlocked()) "Private import finished."
            else if (failures == 0) "$imported ${if (imported == 1) "document" else "documents"} ready to read."
            else if (uris.size == 1) lastError else "$imported imported; $failures failed. $lastError"
        }
    }

    fun favorite(item: LibraryItem) { viewModelScope.launch { app.repository.dao.favorite(item.id, !item.favorite) } }
    fun delete(item: LibraryItem) {
        viewModelScope.launch {
            app.repository.delete(item)
            message.value = "Document removed from this library."
        }
    }
}
