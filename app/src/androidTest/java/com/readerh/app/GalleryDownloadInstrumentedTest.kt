package com.readerh.app

import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.JavaScriptReplyProxy
import com.readerh.app.core.LibraryKind
import com.readerh.app.source.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GalleryDownloadInstrumentedTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ReaderTestApplication

    @Before fun prepare() { app.settings.introductionSeen = true; app.privateAccess.lock() }

    @Test fun lockedDownloadActivityClosesWithoutShowingAWebsite() {
        val intent = Intent(app, PrivateDownloadActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<PrivateDownloadActivity>(intent).use { assertEquals(Lifecycle.State.DESTROYED, it.state) }
    }

    @Test fun browserProducedZipBecomesOneOfflinePrivateGallery(): Unit = runBlocking {
        val site = "https://gallery.example"
        val target = GalleryLookup.resolve("42", site)
        val fixture = archive()
        val encoded = Base64.getEncoder().encodeToString(fixture)
        val html = """<button onclick="save()">Download ZIP</button><script>function save(){
            const data=Uint8Array.from(atob('$encoded'), c=>c.charCodeAt(0));
            const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([data],{type:'application/zip'}));
            a.download='fixture.zip';a.click();URL.revokeObjectURL(a.href);}
            </script>"""
        val offered = CompletableDeferred<OfferedArchive>()
        val chunks = BlobPipe()
        val sessionKey = "fixture-session"
        val ui = Handler(Looper.getMainLooper())
        var writes = 0
        lateinit var browser: GalleryBrowser
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    browser = GalleryBrowser(activity, site, object : BrowserEvents {
                        override fun offer(file: OfferedArchive) { offered.complete(file) }
                        override fun blobMessage(token: String, bytes: String?, finished: Boolean, reply: JavaScriptReplyProxy) {
                            if (token == sessionKey) {
                                if (bytes != null) writes++
                                chunks.receive(bytes, finished) { ui.post { reply.postMessage(token) } }
                            }
                        }
                        override fun pageStarting() = Unit
                        override fun pageProgress(value: Int) = Unit
                        override fun problem(text: String) { offered.completeExceptionally(AssertionError(text)) }
                        override fun rendererLost() { offered.completeExceptionally(AssertionError("Renderer closed")) }
                    })
                    activity.addContentView(browser.view, ViewGroup.LayoutParams(-1, -1))
                    // All URLs are fulfilled in this test; no website, credentials, or external media are used.
                    val delegate = browser.view.webViewClient
                    browser.view.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                            WebResourceResponse("text/html", "UTF-8", (if (request.url.toString() == target.url) html else "").byteInputStream())
                        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { delegate.onPageStarted(view, url, favicon) }
                        override fun onPageFinished(view: WebView, url: String) {
                            delegate.onPageFinished(view, url)
                            if (url == target.url) view.evaluateJavascript("document.querySelector('button').click()", null)
                        }
                    }
                    browser.open(target)
                }
                val offer = withTimeout(25_000) { offered.await() } as OfferedArchive.Blob
                assertEquals(42L, offer.galleryId); assertEquals(fixture.size.toLong(), offer.size); assertEquals(0, writes)
                PrivateStaging.use(app.cacheDir) { file ->
                    scenario.onActivity { browser.sendBlob(offer.ticket, sessionKey) }
                    withTimeout(20_000) { chunks.writeTo(file, offer.size) { _, _ -> } }
                    assertTrue(writes > 1); assertArrayEquals(fixture, file.readBytes())
                    val item = app.repository.importDownloadedGallery(file, offer.galleryId)
                    try {
                        assertEquals(LibraryKind.PRIVATE.name, item.library)
                        assertEquals(listOf(1, 2, 3), app.repository.manifest(item).gallery!!.pages.map { it.number })
                        assertEquals(42L, item.sourceId)
                        assertEquals(item.id, app.repository.importDownloadedGallery(file, 42).id)
                        assertFalse(app.repository.dao.observeLibrary("BOOKS").first().any { it.id == item.id })
                        assertArrayEquals(fixture, app.repository.sourceFile(item).readBytes())
                    } finally { app.repository.delete(item) }
                }
            } finally {
                chunks.cancel()
                scenario.onActivity { browser.close() }
            }
        }
    }

    @Test fun wrongGalleryIdDoesNotCreateALibraryEntry(): Unit = runBlocking {
        val before = app.repository.dao.observeLibrary("PRIVATE").first().map { it.id }
        PrivateStaging.use(app.cacheDir) { file ->
            file.writeBytes(archive())
            assertThrows(IOException::class.java) { runBlocking { app.repository.importDownloadedGallery(file, 81L) } }
        }
        assertEquals(before, app.repository.dao.observeLibrary("PRIVATE").first().map { it.id })
        assertTrue(File(app.cacheDir, "gallery-transfers").list().orEmpty().isEmpty())
    }

    private fun archive(): ByteArray {
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val padding = ByteArray(240 * 1024).also { Random(72).nextBytes(it) }
        return ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            val meta = """{"id":42,"num_pages":3,"title":{"english":"Generated gallery"}}""".toByteArray()
            // Sparse numeric filenames are covered in JVM tests; this provider manifest must be 1..3.
            for ((name, bytes) in listOf("meta.json" to meta, "3.png" to png, "padding.bin" to padding, "2.png" to png, "1.png" to png)) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
        } }.toByteArray()
    }
}
