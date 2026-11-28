package com.readerh.app.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.CRC32
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

object ArchiveInspector {
    private val extensions = setOf("jpg", "jpeg", "png", "webp")
    private val numberPattern = Regex("^[0-9]+$")
    private val json = Json { ignoreUnknownKeys = true }
    const val MAX_ENTRIES = 10_000
    const val MAX_EXPANDED_BYTES = 1024L * 1024 * 1024
    const val MAX_IMAGE_BYTES = 64L * 1024 * 1024

    fun inspect(file: File, fallbackTitle: String): GalleryDescription = ZipFile(file).use { zip ->
        if (zip.size() > MAX_ENTRIES) throw IOException("This archive has too many files.")
        val entries = zip.entries().asSequence().toList()
        var expanded = 0L
        val paths = mutableSetOf<String>()
        entries.filterNot { it.isDirectory }.forEach { entry ->
            val path = ArchivePaths.normalize(entry.name)
            if (!paths.add(path)) throw IOException("The archive contains duplicate file paths.")
            if (entry.size < 0) throw IOException("An archive file has an unknown size.")
            if (entry.size > MAX_EXPANDED_BYTES - expanded) throw IOException("The expanded archive is larger than 1 GB.")
            expanded += entry.size
        }

        val images = entries.filter { entry ->
            !entry.isDirectory && !entry.name.startsWith("__MACOSX/") &&
                entry.name.substringAfterLast('/').substringAfterLast('.', "").lowercase() in extensions
        }.sortedWith { a, b -> NaturalOrder.compare(a.name, b.name) }
        if (images.isEmpty()) throw IOException("No JPEG, PNG, or WebP pages were found in this archive.")

        val numeric = images.map { entry ->
            val stem = entry.name.substringAfterLast('/').substringBeforeLast('.')
            if (numberPattern.matches(stem)) stem.toIntOrNull() else null
        }
        if (numeric.all { it != null } && numeric.filterNotNull().distinct().size != images.size) {
            throw IOException("Two images have the same page number. Give each page a unique number before importing.")
        }
        images.forEach { entry ->
            if (entry.size > MAX_IMAGE_BYTES) throw IOException("A page image is larger than 64 MB.")
            zip.getInputStream(entry).use { stream ->
                if (!hasImageHeader(stream)) throw IOException("A numbered page is not a supported image.")
            }
        }

        val metaEntry = entries.firstOrNull { it.name == "meta.json" }
            ?: entries.firstOrNull { it.name.substringAfterLast('/') == "meta.json" }
        val meta = if (metaEntry != null) {
            if (metaEntry.size > 2 * 1024 * 1024) throw IOException("The gallery metadata is too large.")
            try {
                zip.getInputStream(metaEntry).use {
                    val bytes = it.readNBytes(2 * 1024 * 1024 + 1)
                    if (bytes.size.toLong() != metaEntry.size) throw IOException("The gallery metadata size is invalid.")
                    json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject
                        ?: throw IOException("The gallery metadata is not a JSON object.")
                }
            } catch (error: IOException) { throw error }
            catch (_: Exception) { throw IOException("The gallery metadata is not valid JSON.") }
        } else null
        val expected = (meta?.get("num_pages") as? JsonPrimitive)?.intOrNull
        if (expected != null && expected != images.size) {
            throw IOException("The metadata lists $expected pages, but the archive contains ${images.size} images.")
        }
        val id = (meta?.get("id") as? JsonPrimitive)?.longOrNull
        if (id != null && expected != null && numeric.all { it != null } && numeric.filterNotNull() != (1..expected).toList()) {
            throw IOException("The gallery has missing or unexpected page numbers.")
        }
        val titleObject = meta?.get("title") as? JsonObject
        val title = listOf("english", "japanese").firstNotNullOfOrNull {
            (titleObject?.get(it) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
        } ?: (meta?.get("title") as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) ?: fallbackTitle
        val tags = (meta?.get("tags") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val authors = tags.filter { (it["type"] as? JsonPrimitive)?.contentOrNull in setOf("artist", "group") }
            .mapNotNull { (it["name"] as? JsonPrimitive)?.contentOrNull }.distinct()
        GalleryDescription(
            title = title,
            author = authors.joinToString(" · "),
            sourceId = id,
            tags = tags.mapNotNull { (it["name"] as? JsonPrimitive)?.contentOrNull }.distinct(),
            pages = images.mapIndexed { index, entry ->
                ArchivePage(entry.name, numeric[index] ?: index + 1, entry.name.substringAfterLast('.').lowercase())
            },
        )
    }

    /** ZIP central-directory counts alone cannot detect a damaged transfer inside a page. */
    fun verifyDownloadedPages(file: File, gallery: GalleryDescription, checkActive: () -> Unit = {}) = ZipFile(file).use { zip ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        gallery.pages.forEach { page ->
            val entry = zip.getEntry(page.entry) ?: throw IOException("A downloaded page is missing.")
            val crc = CRC32()
            var count = 0L
            zip.getInputStream(entry).use { input ->
                while (true) {
                    checkActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    count += read; total += read
                    if (count > minOf(entry.size, MAX_IMAGE_BYTES) || total > MAX_EXPANDED_BYTES) throw IOException("A downloaded page exceeds its declared size.")
                    crc.update(buffer, 0, read)
                }
            }
            if (count != entry.size || crc.value != entry.crc) throw IOException("A downloaded page failed its integrity check.")
        }
    }

    fun hasImageHeader(stream: InputStream): Boolean {
        val header = ByteArray(12)
        var count = 0
        while (count < header.size) {
            val read = stream.read(header, count, header.size - count)
            if (read < 0) break
            count += read
        }
        val jpeg = count >= 3 && (header[0].toInt() and 255) == 255 && (header[1].toInt() and 255) == 216 && (header[2].toInt() and 255) == 255
        val png = count >= 8 && header.copyOfRange(0, 8).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        val webp = count >= 12 && String(header, 0, 4, Charsets.US_ASCII) == "RIFF" && String(header, 8, 4, Charsets.US_ASCII) == "WEBP"
        return jpeg || png || webp
    }
}
