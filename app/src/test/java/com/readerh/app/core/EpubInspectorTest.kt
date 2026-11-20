package com.readerh.app.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubInspectorTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun publication(href: String = "text/first%20chapter.xhtml"): File {
        val file = temporary.newFile("${System.nanoTime()}.epub")
        val entries = linkedMapOf(
            "META-INF/container.xml" to """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""",
            "OPS/book.opf" to """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>Reading &amp; Reflow</dc:title><dc:creator>A Reader</dc:creator></metadata><manifest><item id="b" href="text/second.xhtml" media-type="application/xhtml+xml"/><item id="a" href="$href" media-type="application/xhtml+xml"/><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/></manifest><spine><itemref idref="a"/><itemref idref="nav" linear="no"/><itemref idref="b"/></spine></package>""",
            "OPS/text/second.xhtml" to "<html><head><title>Second chapter</title></head><body><p>Second.</p></body></html>",
            "OPS/text/first chapter.xhtml" to "<html><head><title>First chapter</title></head><body><p>First.</p></body></html>",
            "OPS/nav.xhtml" to "<html><body>Navigation</body></html>",
            "OPS/cover.png" to "cover",
        )
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
        } }
        return file
    }

    @Test fun spineOrderAndEncodedRelativeResourcesAreRecovered() {
        val epub = EpubInspector.inspect(publication(), "Fallback")
        assertEquals("Reading & Reflow", epub.title)
        assertEquals("A Reader", epub.author)
        assertEquals(listOf("OPS/text/first chapter.xhtml", "OPS/text/second.xhtml"), epub.chapters.map { it.path })
        assertEquals(listOf("First chapter", "Second chapter"), epub.chapters.map { it.title })
        assertEquals("OPS/cover.png", epub.coverPath)
    }

    @Test fun chaptersAndResourcesAreExtractedWithinTheirOwnRoot() {
        val file = publication()
        val output = temporary.newFolder("publication")
        EpubInspector.inspect(file, "Fallback")
        EpubInspector.extract(file, output)
        assertTrue(File(output, "OPS/text/first chapter.xhtml").readText().contains("First."))
        assertTrue(File(output, "OPS/cover.png").isFile)
    }

    @Test fun externalAndMissingChapterReferencesFail() {
        assertThrows(IOException::class.java) { EpubInspector.inspect(publication("https://example.org/chapter.xhtml"), "External") }
        assertThrows(IOException::class.java) { EpubInspector.inspect(publication("missing.xhtml"), "Missing") }
    }

    @Test fun pathResolutionHandlesDotsAndLiteralPlusWithoutEscaping() {
        assertEquals("OPS/images/cover image.png", ArchivePaths.resolve("OPS/text/chapter.xhtml", "../images/cover%20image.png#view"))
        assertEquals("OPS/text/a+b.xhtml", ArchivePaths.resolve("OPS/text/chapter.xhtml", "a+b.xhtml"))
        assertThrows(IOException::class.java) { ArchivePaths.resolve("OPS/book.opf", "../../outside.xhtml") }
        assertThrows(IOException::class.java) { ArchivePaths.normalize("C:\\outside.jpg") }
        assertThrows(IOException::class.java) { ArchivePaths.normalize("/outside.jpg") }
    }
}
