package com.readerh.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.readerh.app.core.ArchiveInspector
import com.readerh.app.core.DocumentFormat
import com.readerh.app.core.DocumentManifest
import com.readerh.app.core.EpubInspector
import com.readerh.app.core.LibraryKind
import com.readerh.app.reader.ImageDecoding
import com.readerh.app.reader.PdfPageSource
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LibraryRepository(private val context: Context, val dao: LibraryDao) {
    private val imports = Mutex()
    val json = Json { ignoreUnknownKeys = true }
    private val root = File(context.filesDir, "library")

    fun directory(item: LibraryItem) = File(root, "${item.library.lowercase()}/${item.id}")
    fun sourceFile(item: LibraryItem) = File(directory(item), "source.${when (DocumentFormat.valueOf(item.format)) {
        DocumentFormat.PDF -> "pdf"
        DocumentFormat.EPUB -> "epub"
        DocumentFormat.ARCHIVE -> "zip"
    }}")
    fun coverFile(item: LibraryItem) = File(directory(item), "cover.png")
    fun manifest(item: LibraryItem): DocumentManifest = json.decodeFromString(item.manifest)

    suspend fun import(uri: Uri, kind: LibraryKind, onPhase: (String) -> Unit = {}): LibraryItem =
        importDocument(uri, kind, false, null, onPhase)

    suspend fun importDownloadedGallery(file: File, galleryId: Long?, onPhase: (String) -> Unit = {}): LibraryItem =
        importDocument(Uri.fromFile(file), LibraryKind.PRIVATE, true, galleryId, onPhase)

    private suspend fun importDocument(uri: Uri, kind: LibraryKind, downloaded: Boolean, galleryId: Long?, onPhase: (String) -> Unit): LibraryItem = imports.withLock {
        withContext(Dispatchers.IO) {
            var filename = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported document"
            if (downloaded) filename = galleryId?.let { "Gallery $it.zip" } ?: "Downloaded gallery.zip"
            else context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) filename = cursor.getString(0) ?: filename
            }
            val id = UUID.randomUUID().toString()
            val directory = File(root, "${kind.name.lowercase()}/$id")
            if (!directory.mkdirs()) throw IOException("Could not create the document folder.")
            val temporary = File(directory, "import.part")
            try {
                onPhase("Copying document")
                val digest = MessageDigest.getInstance("SHA-256")
                var byteCount = 0L
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException("This file could not be opened.")
                input.use { stream ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = stream.read(buffer)
                            if (count < 0) break
                            byteCount += count
                            if (byteCount > 1024L * 1024 * 1024) throw IOException("Documents up to 1 GB can be imported.")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                    }
                }
                if (byteCount == 0L) throw IOException("This file is empty.")
                val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                dao.findDuplicate(kind.name, hash)?.let {
                    if (downloaded && (it.format != DocumentFormat.ARCHIVE.name || galleryId != null && it.sourceId != null && it.sourceId != galleryId)) {
                        throw IOException("The downloaded file doesn't match this gallery.")
                    }
                    directory.deleteRecursively()
                    return@withContext it
                }
                onPhase("Checking pages")
                val header = temporary.inputStream().use { stream -> ByteArray(4).also { stream.read(it) } }
                val isPdf = String(header, Charsets.US_ASCII) == "%PDF"
                val isZip = header[0] == 80.toByte() && header[1] == 75.toByte()
                val format = when {
                    isPdf -> DocumentFormat.PDF
                    isZip -> if (filename.endsWith(".epub", true) || ZipFile(temporary).use { it.getEntry("META-INF/container.xml") != null }) DocumentFormat.EPUB else DocumentFormat.ARCHIVE
                    else -> throw IOException("Choose a PDF, EPUB, ZIP, or CBZ file.")
                }
                if (kind == LibraryKind.BOOKS && format == DocumentFormat.ARCHIVE) throw IOException("Import comic archives through the private library. Press and hold Reader to open it.")
                if (downloaded && format != DocumentFormat.ARCHIVE) throw IOException("The website did not deliver an image archive.")
                val fallback = filename.substringBeforeLast('.', filename).replace('_', ' ').trim()
                var title = fallback
                var author = ""
                var sourceId: Long? = null
                var tags = ""
                val manifest: DocumentManifest
                val count: Int
                when (format) {
                    DocumentFormat.PDF -> {
                        count = try { PdfPageSource(temporary).use { it.pageCount } }
                        catch (_: SecurityException) { throw IOException("This PDF is password-protected. Import an unlocked copy.") }
                        if (count == 0) throw IOException("This PDF has no pages.")
                        manifest = DocumentManifest()
                    }
                    DocumentFormat.EPUB -> {
                        val epub = EpubInspector.inspect(temporary, fallback)
                        EpubInspector.extract(temporary, File(directory, "epub"))
                        title = epub.title; author = epub.author; count = epub.chapters.size
                        manifest = DocumentManifest(epub = epub)
                    }
                    DocumentFormat.ARCHIVE -> {
                        val description = ArchiveInspector.inspect(temporary, fallback)
                        if (galleryId != null && description.sourceId != null && description.sourceId != galleryId) throw IOException("The downloaded ZIP belongs to a different gallery.")
                        if (downloaded) {
                            val job = currentCoroutineContext()
                            ArchiveInspector.verifyDownloadedPages(temporary, description) { job.ensureActive() }
                        }
                        val gallery = if (description.sourceId == null && galleryId != null) description.copy(sourceId = galleryId) else description
                        title = gallery.title; author = gallery.author; sourceId = gallery.sourceId
                        tags = gallery.tags.joinToString(" "); count = gallery.pages.size
                        manifest = DocumentManifest(gallery = gallery)
                    }
                }
                val source = File(directory, "source.${when (format) { DocumentFormat.PDF -> "pdf"; DocumentFormat.EPUB -> "epub"; DocumentFormat.ARCHIVE -> "zip" }}")
                if (!temporary.renameTo(source)) throw IOException("Could not finish storing this document.")
                val item = LibraryItem(id, kind.name, format.name, title, author, sourceId, tags, count, byteCount, hash, json.encodeToString(manifest))
                onPhase("Preparing cover")
                runCatching { createCover(item, manifest) }
                currentCoroutineContext().ensureActive()
                withContext(kotlinx.coroutines.NonCancellable) { dao.insert(item) }
                item
            } catch (error: Exception) {
                directory.deleteRecursively()
                throw error
            }
        }
    }

    private fun createCover(item: LibraryItem, manifest: DocumentManifest) {
        val bitmap = when (DocumentFormat.valueOf(item.format)) {
            DocumentFormat.PDF -> PdfPageSource(sourceFile(item)).use { it.render(0, 240, 360) }
            DocumentFormat.ARCHIVE -> ZipFile(sourceFile(item)).use { zip ->
                val entry = zip.getEntry(manifest.gallery!!.pages.first().entry)
                ImageDecoding.decode({ zip.getInputStream(entry) }, 360, 540)
            }
            DocumentFormat.EPUB -> {
                val path = manifest.epub?.coverPath ?: return
                val file = File(directory(item), "epub/$path")
                ImageDecoding.decode({ file.inputStream() }, 360, 540)
            }
        }
        coverFile(item).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    suspend fun delete(item: LibraryItem) = withContext(Dispatchers.IO) {
        dao.deleteBookmarks(item.id)
        dao.delete(item.id)
        directory(item).deleteRecursively()
    }
}
