package com.readerh.app.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource

object EpubInspector {
    private const val MAX_XML_BYTES = 4L * 1024 * 1024

    fun inspect(file: File, fallbackTitle: String): EpubPublication = ZipFile(file).use { zip ->
        val entries = zip.entries().asSequence().toList()
        if (entries.size > ArchiveInspector.MAX_ENTRIES) throw IOException("This EPUB contains too many files.")
        var expanded = 0L
        val paths = mutableSetOf<String>()
        entries.filterNot { it.isDirectory }.forEach {
            if (!paths.add(ArchivePaths.normalize(it.name))) throw IOException("The EPUB contains duplicate file paths.")
            if (it.size < 0) throw IOException("An EPUB resource has an unknown size.")
            expanded += it.size
            if (expanded > ArchiveInspector.MAX_EXPANDED_BYTES || it.size > ArchiveInspector.MAX_IMAGE_BYTES) {
                throw IOException("An EPUB resource exceeds the import size limit.")
            }
        }

        fun xml(path: String): Document {
            val entry = zip.getEntry(path) ?: throw IOException("The EPUB is missing its publication index.")
            if (entry.size > MAX_XML_BYTES) throw IOException("The EPUB publication index is too large.")
            return zip.getInputStream(entry).use(::parseXml)
        }
        val container = xml("META-INF/container.xml")
        val packagePath = container.elements("rootfile").firstOrNull()?.getAttribute("full-path")
            ?.let(ArchivePaths::normalize)?.takeIf(String::isNotBlank)
            ?: throw IOException("The EPUB does not identify its publication.")
        val opf = xml(packagePath)
        val manifest = opf.elements("item").associateBy { it.getAttribute("id") }
        val title = opf.elements("title").firstOrNull()?.textContent?.trim()?.takeIf(String::isNotBlank) ?: fallbackTitle
        val author = opf.elements("creator").map { it.textContent.trim() }.filter(String::isNotBlank).distinct().joinToString(", ")
        val chapters = opf.elements("itemref").filter { it.getAttribute("linear") != "no" }.map { ref ->
            val item = manifest[ref.getAttribute("idref")] ?: throw IOException("An EPUB chapter is missing from the manifest.")
            val path = ArchivePaths.resolve(packagePath, item.getAttribute("href"))
            val entry = zip.getEntry(path) ?: throw IOException("The EPUB is missing a chapter file.")
            if (entry.size > MAX_XML_BYTES) throw IOException("An EPUB chapter is larger than 4 MB.")
            val content = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            val heading = Regex("<(?:[a-z]+:)?(?:title|h1)[^>]*>(.*?)</(?:[a-z]+:)?(?:title|h1)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(content)?.groupValues?.get(1)?.replace(Regex("<[^>]+>"), "")?.trim()
            EpubChapter(path, heading?.takeIf(String::isNotBlank) ?: "Chapter ${refIndex(opf, ref) + 1}")
        }
        if (chapters.isEmpty()) throw IOException("This EPUB has no readable chapters.")
        val coverId = opf.elements("meta").firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
        val cover = manifest.values.firstOrNull { "cover-image" in it.getAttribute("properties").split(' ') }
            ?: manifest[coverId]
        val coverPath = cover?.let { ArchivePaths.resolve(packagePath, it.getAttribute("href")) }
            ?.takeIf { zip.getEntry(it) != null }
        EpubPublication(title, author, chapters, coverPath)
    }

    fun extract(file: File, directory: File) = ZipFile(file).use { zip ->
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Could not create the EPUB resource folder.")
        var expanded = 0L
        zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
            val destination = ArchivePaths.destination(directory, entry.name)
            if (!destination.parentFile!!.mkdirs() && !destination.parentFile!!.isDirectory) throw IOException("Could not store an EPUB resource.")
            zip.getInputStream(entry).use { input -> destination.outputStream().use { output ->
                var written = 0L
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    written += count; expanded += count
                    if (written > ArchiveInspector.MAX_IMAGE_BYTES || expanded > ArchiveInspector.MAX_EXPANDED_BYTES) throw IOException("An EPUB resource exceeds the import size limit.")
                    output.write(buffer, 0, count)
                }
            } }
        }
    }

    private fun refIndex(opf: Document, ref: Element): Int = opf.elements("itemref").indexOf(ref)

    private fun Document.elements(name: String): List<Element> {
        val nodes = getElementsByTagNameNS("*", name)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun parseXml(stream: InputStream): Document {
        try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                listOf(
                    "http://xml.org/sax/features/external-general-entities",
                    "http://xml.org/sax/features/external-parameter-entities",
                    "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                ).forEach { feature -> runCatching { setFeature(feature, false) } }
            }
            return factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }.parse(stream)
        } catch (_: Exception) { throw IOException("The EPUB publication index is not valid XML.") }
    }
}
