package com.readerh.app.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveInspectorTest {
    @get:Rule val temporary = TemporaryFolder()
    private val jpeg = byteArrayOf(-1, -40, -1, -32, 0, 0, 0, 0, 0, 0, 0, 0)
    private val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 0)
    private val webp = "RIFF0000WEBP".toByteArray()

    private fun archive(vararg entries: Pair<String, ByteArray>): File {
        val file = temporary.newFile("${System.nanoTime()}.zip")
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
        } }
        return file
    }

    @Test fun numericOrderDoesNotFollowArchiveOrderOrImageExtension() {
        val file = archive("10.webp" to webp, "2.png" to png, "1.jpg" to jpeg, "11.jpg" to jpeg)
        val gallery = ArchiveInspector.inspect(file, "Local archive")
        assertEquals(listOf("1.jpg", "2.png", "10.webp", "11.jpg"), gallery.pages.map { it.entry })
        assertEquals(listOf(1, 2, 10, 11), gallery.pages.map { it.number })
    }

    @Test fun metadataTitleAndArtistAreRecovered() {
        val meta = """{"id":123,"num_pages":2,"title":{"english":"A title","japanese":"別の題名"},"tags":[{"id":1,"type":"artist","name":"An artist"},{"id":2,"type":"language","name":"english"}]}"""
        val gallery = ArchiveInspector.inspect(archive("meta.json" to meta.toByteArray(), "2.png" to png, "1.jpg" to jpeg), "Filename")
        assertEquals("A title", gallery.title)
        assertEquals("An artist", gallery.author)
        assertEquals(123L, gallery.sourceId)
        assertEquals(listOf("An artist", "english"), gallery.tags)
    }

    @Test fun repeatedImageBytesRemainSeparatePages() {
        val gallery = ArchiveInspector.inspect(archive("1.jpg" to jpeg, "2.jpg" to jpeg), "Repeated")
        assertEquals(2, gallery.pages.size)
        assertEquals(listOf(1, 2), gallery.pages.map { it.number })
    }

    @Test fun missingPagesAndAmbiguousNumbersFailImport() {
        val meta = """{"id":123,"num_pages":2}""".toByteArray()
        assertThrows(IOException::class.java) { ArchiveInspector.inspect(archive("meta.json" to meta, "1.jpg" to jpeg, "3.png" to png), "Missing") }
        assertThrows(IOException::class.java) { ArchiveInspector.inspect(archive("1.jpg" to jpeg, "01.png" to png), "Ambiguous") }
    }

    @Test fun metadataCountAndImageHeaderAreValidated() {
        assertThrows(IOException::class.java) { ArchiveInspector.inspect(archive("meta.json" to "{\"num_pages\":3}".toByteArray(), "1.jpg" to jpeg), "Incomplete") }
        assertThrows(IOException::class.java) { ArchiveInspector.inspect(archive("1.jpg" to "not an image".toByteArray()), "Invalid") }
    }

    @Test fun unsafeAndMetadataOnlyArchivesAreRejected() {
        assertThrows(IOException::class.java) { ArchiveInspector.inspect(archive("../1.jpg" to jpeg), "Unsafe") }
        assertThrows(IOException::class.java) { ArchiveInspector.inspect(archive("meta.json" to "{}".toByteArray()), "Empty") }
    }

    @Test fun allFourUserArchivesPreserveTheirActualPagination() {
        val directory = File(System.getProperty("reader.fixtureDir", "private-library-test-data"))
        val files = directory.listFiles()?.filter { it.extension.equals("zip", true) }.orEmpty()
        assumeTrue("Private user fixtures are optional outside this workspace", files.isNotEmpty())
        val expected = mapOf(533618L to 37, 698001L to 39, 698402L to 47, 698460L to 65)
        assertEquals(4, files.size)
        files.forEach { file ->
            val gallery = ArchiveInspector.inspect(file, "Fixture")
            assertEquals(expected[gallery.sourceId], gallery.pages.size)
            assertEquals((1..gallery.pages.size).toList(), gallery.pages.map { it.number })
            if (gallery.sourceId == 698460L) assertEquals("35.png", gallery.pages[34].entry)
            if (gallery.sourceId == 533618L) ZipFile(file).use { zip ->
                assertEquals(zip.getEntry("2.jpg").crc, zip.getEntry("35.jpg").crc)
                assertEquals(37, gallery.pages.size)
            }
        }
    }
}
