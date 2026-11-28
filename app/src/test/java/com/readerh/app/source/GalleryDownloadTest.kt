package com.readerh.app.source

import com.readerh.app.core.ArchiveInspector
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GalleryDownloadTest {
    @get:Rule val temp = TemporaryFolder()
    private val site = "https://gallery.example"
    private val image = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 25, 31, 40, 57, 69)

    private fun zip(): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for (name in listOf("10.png", "1.png", "2.png")) {
                zip.putNextEntry(ZipEntry(name).apply {
                    method = ZipEntry.STORED; size = image.size.toLong(); compressedSize = size; crc = CRC32().apply { update(image) }.value
                }); zip.write(image); zip.closeEntry()
            }
        }
    }.toByteArray()

    @Test fun completeGalleryLinkAndBareCodeResolveToSameGallery() {
        val target = GalleryLookup.resolve("https://GALLERY.example:443/g/234/?shared=1#page", "")
        assertEquals(GalleryTarget(site, "$site/g/234/"), target)
        assertEquals(target, GalleryLookup.resolve(" #000234 ", target.origin))
        assertEquals(234L, GalleryLookup.galleryId(target.url))
    }

    @Test fun nameSearchEncodesExactlyOneQueryParameter() {
        val target = GalleryLookup.resolve("Café & 雪 #2", "gallery.example/")
        assertEquals("/search/", URI(target.url).path)
        assertEquals("q=Caf%C3%A9+%26+%E9%9B%AA+%232", URI(target.url).rawQuery)
    }

    @Test fun lookupRejectsInvalidLinksNumbersAndMissingSite() {
        for (value in listOf("http://gallery.example/g/2/", "https://user:pass@gallery.example/g/2/", "https://gallery.example:8181/g/2", "$site/g/not-a-code/", "0", "9999999999999999999999")) {
            assertThrows(IllegalArgumentException::class.java) { GalleryLookup.resolve(value, site) }
        }
        assertThrows(IllegalArgumentException::class.java) { GalleryLookup.resolve("A title", "") }
        assertThrows(IllegalArgumentException::class.java) { GalleryLookup.resolve("256", "$site/login/") }
    }

    private class Response(url: URL, private val status: Int, val body: ByteArray = byteArrayOf(), val location: String? = null, val length: Long = body.size.toLong()) : HttpURLConnection(url) {
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = if (name == "Location") location else null
        override fun getContentLengthLong() = length
        override fun getInputStream() = body.inputStream()
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun disconnect() = Unit
    }

    @Test fun authenticatedDownloadAndCdnRedirectKeepCookiesOnSiteAndPreservePages() {
        val bytes = zip()
        val cdn = "https://files.gallery.example/download/asset?signature=example"
        val first = Response(URI("$site/download").toURL(), 302, location = cdn)
        val second = Response(URI(cdn).toURL(), 200, bytes)
        val connections = listOf(first, second).iterator()
        val file = temp.newFile()
        ArchiveHttpTransfer { connections.next() }.fetch(site, "$site/download", file, "test-browser", { "session=fixture" }) { _, _ -> }
        assertEquals("session=fixture", first.getRequestProperty("Cookie"))
        assertNull(second.getRequestProperty("Cookie")); assertNull(second.getRequestProperty("Referer"))
        assertArrayEquals(bytes, file.readBytes())
        val gallery = ArchiveInspector.inspect(file, "Example")
        ArchiveInspector.verifyDownloadedPages(file, gallery)
        assertEquals(listOf(1, 2, 10), gallery.pages.map { it.number })
    }

    @Test fun invalidRedirectsAreStoppedBeforeASecondRequest() {
        for (url in listOf("https://notgallery.example/a.zip", "$site.unrelated.example/a.zip", "http://gallery.example/a.zip", "file:///tmp/a.zip")) {
            var calls = 0
            val transfer = ArchiveHttpTransfer { calls++; Response(it.toURL(), 302, location = url) }
            assertThrows(TransferFailure::class.java) { transfer.fetch(site, "$site/save", temp.newFile(), "test", { null }) { _, _ -> } }
            assertEquals(1, calls)
        }
    }

    @Test fun cancelledPartialFailedAndHtmlResponsesLeaveNoStagedArchive() {
        val archive = zip()
        val url = URI("$site/download").toURL()
        val cases = listOf(Response(url, 200, "<html>please sign in</html>".toByteArray()), Response(url, 200, archive, length = archive.size.toLong() + 5),
            Response(url, 403), Response(url, 429), Response(url, 200, archive, length = MAX_ARCHIVE_BYTES + 1))
        for (res in cases) {
            assertThrows(IOException::class.java) { runBlocking { PrivateStaging.use(temp.root) {
                ArchiveHttpTransfer { res }.fetch(site, url.toString(), it, "test", { null }) { _, _ -> }
            } } }
        }
        runBlocking {
            val entered = CompletableDeferred<Unit>()
            val job = launch { PrivateStaging.use(temp.root) { file -> entered.complete(Unit); BlobPipe().writeTo(file, 1024L) { _, _ -> } } }
            entered.await(); job.cancelAndJoin()
        }
        assertTrue(File(temp.root, "gallery-transfers").list().orEmpty().isEmpty())
    }

    @Test fun blobSlicesAreAcknowledgedAndTruncatedCompletionFails(): Unit = runBlocking {
        val file = temp.newFile()
        val source = zip()
        val pipe = BlobPipe()
        val writer = async { pipe.writeTo(file, source.size.toLong()) { _, _ -> } }
        for (chunk in source.toList().chunked(3)) {
            val ack = CompletableDeferred<Unit>()
            pipe.receive(Base64.getEncoder().encodeToString(chunk.toByteArray()), false) { ack.complete(Unit) }
            ack.await()
        }
        pipe.receive(null, true) {}; writer.await(); pipe.cancel()
        assertArrayEquals(source, file.readBytes())
        val incomplete = BlobPipe().also { it.receive(null, true) {} }
        assertThrows(IOException::class.java) { runBlocking { incomplete.writeTo(file, 1024) { _, _ -> } } }
    }

    @Test fun damagedPageDetectedEvenWithPlausibleArchiveSizeAndImageHeader() {
        val data = zip()
        val imageStart = (0..data.size - image.size).first { data.copyOfRange(it, it + image.size).contentEquals(image) }
        data[imageStart + image.lastIndex] = 0
        val file = temp.newFile().apply { writeBytes(data) }
        val gallery = ArchiveInspector.inspect(file, "Example")
        assertThrows(IOException::class.java) { ArchiveInspector.verifyDownloadedPages(file, gallery) }
    }
}
