package com.readerh.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.view.WindowManager
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.readerh.app.core.LibraryKind
import com.readerh.app.data.LibraryItem
import com.readerh.app.reader.PdfPageSource
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderInstrumentedTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ReaderApplication

    @Before fun dismissIntroduction() {
        check(app is ReaderTestApplication) { "Instrumented tests must use isolated application storage." }
        runBlocking { withContext(Dispatchers.IO) { app.database.clearAllTables(); File(app.filesDir, "library").deleteRecursively() } }
        rule.activityRule.scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        rule.waitForIdle()
        if (rule.onAllNodesWithText("Got it").fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithText("Got it").performClick()
        app.privateAccess.lock()
    }

    @After fun closeReaders() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<ReaderActivity>().forEach { it.finish() }
        }
        app.privateAccess.lock()
    }

    @Test fun pdfActuallyRendersAndPageTurnsPersist(): Unit = runBlocking {
        val item = app.repository.import(Uri.fromFile(pdf()), LibraryKind.BOOKS)
        assertEquals(3, item.pageCount)
        PdfPageSource(app.repository.sourceFile(item)).use { source ->
            val image = source.render(0, 360, 640)
            assertTrue(image.width > 0 && image.height > 0)
        }
        open(item)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("reader-next").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("reader-next").performClick()
        rule.waitUntil(15_000) { runBlocking { app.repository.dao.get(item.id)?.currentPage == 1 } }
        rule.onNodeWithTag("reader-position").assertTextContains("2 / 3", substring = true)
        screenshot("pdf-phone.png")
        rule.onNodeWithTag("reader-bookmark").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Remove bookmark").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("reader-position").performClick()
        rule.onNodeWithText("Go", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("reader-next").assertIsEnabled().performClick()
        rule.waitUntil(5_000) { runBlocking { app.repository.dao.get(item.id)?.currentPage == 2 } }
        rule.onNodeWithTag("reader-previous").performClick()
        rule.waitUntil(5_000) { runBlocking { app.repository.dao.get(item.id)?.currentPage == 1 } }
        rule.onNodeWithContentDescription("Back to library").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Continue reading").fetchSemanticsNodes().isNotEmpty() }
        screenshot("library-phone.png")
    }

    @Test fun epubExecutesLocalPaginationAndRestoresChapterPosition(): Unit = runBlocking {
        val item = app.repository.import(Uri.fromFile(epub()), LibraryKind.BOOKS)
        assertEquals("Windows and margins", item.title)
        assertEquals(2, item.pageCount)
        open(item)
        try {
            rule.waitUntil(20_000) { runBlocking { (app.repository.dao.get(item.id)?.chapterPageCount ?: 1) > 1 } }
        } catch (error: Throwable) {
            val diagnostics = epubDiagnostics()
            if (diagnostics != "No active EPUB WebView") screenshot("epub-failure.png")
            throw AssertionError("EPUB pagination did not become ready: $diagnostics", error)
        }
        val initial = app.repository.dao.get(item.id)!!
        assertTrue("Fixture pagination must have a usable page measure: ${epubDiagnostics()}", initial.chapterPageCount in 2..100)
        screenshot("epub-first.png")
        rule.onNodeWithTag("reader-next").performClick()
        rule.waitUntil(15_000) { runBlocking { app.repository.dao.get(item.id)?.currentPage == 1 } }
        screenshot("epub-phone.png")
        rule.onNodeWithContentDescription("Back to library").performClick()
        open(item)
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("reader-position").fetchSemanticsNodes().any { it.config.toString().contains("2 /") } }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val reader = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<ReaderActivity>().single()
            fun find(view: View): WebView? {
                if (view is WebView) return view
                if (view is ViewGroup) for (index in 0 until view.childCount) find(view.getChildAt(index))?.let { return it }
                return null
            }
            find(reader.window.decorView)!!.evaluateJavascript("document.getElementById('second-link').click()", null)
        }
        rule.waitUntil(15_000) { runBlocking { app.repository.dao.get(item.id)?.let { it.chapter == 1 && it.currentPage > 0 } == true } }
        rule.onNodeWithContentDescription("Back to library").performClick()
    }

    @Test fun mixedComicPagesRemainOrderedAndPrivateReaderRequiresUnlock(): Unit = runBlocking {
        val item = app.repository.import(Uri.fromFile(comic()), LibraryKind.PRIVATE)
        val gallery = app.repository.manifest(item).gallery!!
        assertEquals(listOf("1.jpg", "2.png", "3.webp", "4.jpg"), gallery.pages.map { it.entry })
        assertEquals(4, gallery.pages.size)
        assertFalse(app.privateAccess.isUnlocked())
        open(item)
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Couldn't open this document").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Back to library").performClick()
        app.privateAccess.setPin("2648")
        open(item)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("reader-next").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("reader-next").performClick()
        rule.waitUntil(15_000) { runBlocking { app.repository.dao.get(item.id)?.currentPage == 1 } }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val reader = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<ReaderActivity>().single()
            assertTrue(reader.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        rule.onNodeWithContentDescription("Back to library").performClick()
    }

    @Test fun pinValidationAndBackgroundRelockingProtectThePrivateLibrary(): Unit = runBlocking {
        app.privateAccess.setPin("2648")
        app.privateAccess.lock()
        assertNotNull(app.privateAccess.verify("9999"))
        assertFalse(app.privateAccess.isUnlocked())
        assertNull(app.privateAccess.verify("2648"))
        assertTrue(app.privateAccess.isUnlocked())
        app.privateAccess.lock()
        val pendingVerification = async(start = CoroutineStart.UNDISPATCHED) { app.privateAccess.verify("2648") }
        app.privateAccess.lock()
        assertNotNull("Background locking must invalidate an in-flight PIN check", pendingVerification.await())
        assertFalse(app.privateAccess.isUnlocked())
        assertNull(app.privateAccess.verify("2648"))
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        val deadline = System.currentTimeMillis() + 5_000
        while (app.privateAccess.isUnlocked() && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertFalse("Private session must lock when the application backgrounds", app.privateAccess.isUnlocked())
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        rule.onNodeWithTag("library-title").assertTextEquals("Reader")
    }

    private fun open(item: LibraryItem) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            rule.activity.startActivity(Intent(rule.activity, ReaderActivity::class.java).putExtra(ReaderActivity.ITEM_ID, item.id))
        }
    }

    private fun pdf(): File {
        val file = File(app.cacheDir, "Northbound notes.pdf")
        val document = PdfDocument()
        try {
            for (index in 1..3) {
                val page = document.startPage(PdfDocument.PageInfo.Builder(600, 840, index).create())
                page.canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(36, 61, 148); textSize = 34f }
                page.canvas.drawText("Northbound notes", 48f, 90f, paint)
                paint.textSize = 20f; paint.color = Color.DKGRAY
                page.canvas.drawText("A generated reading sample. Page $index.", 48f, 140f, paint)
                for (line in 0..15) page.canvas.drawText("The page stays readable as the next leaf turns.", 48f, 200f + line * 28, paint)
                document.finishPage(page)
            }
            file.outputStream().use(document::writeTo)
        } finally { document.close() }
        return file
    }

    private fun epub(): File {
        val file = File(app.cacheDir, "Windows and margins.epub")
        val paragraphs = (1..100).joinToString("") { "<p>Paragraph $it. A reading window makes room for words. The columns follow the size of the screen, and the reader can return to the same place after closing the book.</p>" }
        val entries = listOf(
            "mimetype" to "application/epub+zip".toByteArray(),
            "META-INF/container.xml" to """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""".toByteArray(),
            "OPS/book.opf" to """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>Windows and margins</dc:title><dc:creator>Reader sample</dc:creator></metadata><manifest><item id="a" href="one.xhtml" media-type="application/xhtml+xml"/><item id="b" href="two.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="a"/><itemref idref="b"/></spine></package>""".toByteArray(),
            "OPS/one.xhtml" to "<html><head><title>Room for words</title></head><body><h1>Room for words</h1><p><a id='second-link' href='two.xhtml#section'>A section in the next chapter</a></p>$paragraphs</body></html>".toByteArray(),
            "OPS/two.xhtml" to "<html><head><title>A second window</title></head><body><h1>A second window</h1>$paragraphs<h2 id='section'>The referenced section</h2><p>Cross-chapter links arrive at this section.</p></body></html>".toByteArray(),
        )
        zip(file, entries)
        return file
    }

    private fun comic(): File {
        val file = File(app.cacheDir, "Generated comic.cbz")
        fun image(format: Bitmap.CompressFormat, label: String): ByteArray {
            val bitmap = Bitmap.createBitmap(480, 720, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(36, 61, 148); textSize = 28f }
            canvas.drawText(label, 40f, 80f, paint)
            val bytes = java.io.ByteArrayOutputStream()
            bitmap.compress(format, 95, bytes)
            return bytes.toByteArray()
        }
        val repeated = image(Bitmap.CompressFormat.JPEG, "Generated page")
        zip(file, listOf("3.webp" to image(Bitmap.CompressFormat.WEBP_LOSSLESS, "Page three"), "1.jpg" to repeated, "4.jpg" to repeated, "2.png" to image(Bitmap.CompressFormat.PNG, "Page two")))
        return file
    }

    private fun zip(file: File, entries: List<Pair<String, ByteArray>>) {
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
    }

    private fun screenshot(name: String) {
        rule.waitForIdle()
        Thread.sleep(800) // Allow the native compositor and cross-activity transitions to settle.
        val directory = File(app.getExternalFilesDir(null), "qa").apply { mkdirs() }
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun epubDiagnostics(): String {
        val latch = CountDownLatch(1)
        var result = "No active EPUB WebView"
        fun find(view: View): WebView? {
            if (view is WebView) return view
            if (view is ViewGroup) for (index in 0 until view.childCount) find(view.getChildAt(index))?.let { return it }
            return null
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val reader = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<ReaderActivity>().firstOrNull()
            val web = reader?.window?.decorView?.let(::find)
            if (web == null) latch.countDown()
            else web.evaluateJavascript("JSON.stringify({url:location.href,ready:document.readyState,bridge:typeof window.NativeReader,pager:typeof window.readerPager,body:document.body && document.body.innerHTML.length,content:!!document.getElementById('reader-content'),width:window.innerWidth,height:window.innerHeight,scroll:document.getElementById('reader-content')?.scrollWidth,column:document.getElementById('reader-content') && getComputedStyle(document.getElementById('reader-content')).columnWidth,contentHeight:document.getElementById('reader-content') && getComputedStyle(document.getElementById('reader-content')).height,paragraph:document.querySelector('p') && {width:document.querySelector('p').getBoundingClientRect().width,height:document.querySelector('p').getBoundingClientRect().height,font:getComputedStyle(document.querySelector('p')).fontSize,line:getComputedStyle(document.querySelector('p')).lineHeight},columns:document.body.dataset.columns})") {
                result = it
                latch.countDown()
            }
        }
        latch.await(5, TimeUnit.SECONDS)
        return result
    }
}
