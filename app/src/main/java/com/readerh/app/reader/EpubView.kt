package com.readerh.app.reader

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.readerh.app.core.ArchivePaths
import com.readerh.app.core.ReaderPreferences
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

class EpubController {
    private val main = Handler(Looper.getMainLooper())
    var view: WebView? = null
    var generation = 0
    @Volatile var documentUrl: String? = null
    @Volatile var documentHtml: ByteArray = ByteArray(0)
    var loading by mutableStateOf(true)
    fun turn(forward: Boolean) { onMain { if (!loading) view?.evaluateJavascript("window.readerPager && window.readerPager.turn($forward)", null) } }
    fun go(page: Int) { onMain { if (!loading) view?.evaluateJavascript("window.readerPager && window.readerPager.go($page)", null) } }
    fun anchor(id: String) { onMain { if (!loading) view?.evaluateJavascript("window.readerPager && window.readerPager.anchor(${org.json.JSONObject.quote(id)})", null) } }
    fun snapshot(): Bitmap? {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val capture = FutureTask<Bitmap?> { snapshot() }
            main.post(capture)
            return runCatching { capture.get(2, TimeUnit.SECONDS) }.getOrNull()
        }
        val web = view ?: return null
        if (web.width <= 0 || web.height <= 0) return null
        return Bitmap.createBitmap(web.width, web.height, Bitmap.Config.ARGB_8888).also { web.draw(Canvas(it)) }
    }
    private fun onMain(action: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post { action() } }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubView(
    controller: EpubController,
    directory: File,
    chapters: List<com.readerh.app.core.EpubChapter>,
    chapter: Int,
    initialPage: Int,
    initialFraction: Float,
    preferences: ReaderPreferences,
    spread: Boolean,
    viewport: IntSize,
    onPosition: (Int, Int) -> Unit,
    onTurn: (Boolean) -> Unit,
    onBoundary: (Boolean) -> Unit,
    onTap: () -> Unit,
    onChapterLink: (Int, String?) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val position by rememberUpdatedState(onPosition)
    val turn by rememberUpdatedState(onTurn)
    val boundary by rememberUpdatedState(onBoundary)
    val tap by rememberUpdatedState(onTap)
    val link by rememberUpdatedState(onChapterLink)
    val main = remember { Handler(Looper.getMainLooper()) }
    val assetPrefix = remember(directory) { "/epub/${directory.parentFile!!.name}/" }
    val loader = remember(directory) { WebViewAssetLoader.Builder().addPathHandler(assetPrefix, WebViewAssetLoader.InternalStoragePathHandler(context, directory)).build() }
    var ready by remember { mutableStateOf(false) }
    AndroidView(modifier = Modifier.fillMaxSize(), factory = {
        WebView(it).apply {
            settings.javaScriptEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.setSupportMultipleWindows(false)
            isHorizontalScrollBarEnabled = false
            isVerticalScrollBarEnabled = false
            addJavascriptInterface(EpubJavascriptBridge(controller, main,
                { page, count -> position(page, count) }, { turn(it) }, { boundary(it) }, { tap() }), "NativeReader")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val uri = request?.url ?: return denied()
                    if (uri.scheme != "https" || uri.host != "appassets.androidplatform.net" || !uri.path.orEmpty().startsWith(assetPrefix)) return denied()
                    if (request.isForMainFrame && uri.toString() == controller.documentUrl) {
                        return WebResourceResponse("text/html", "UTF-8", 200, "OK", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(controller.documentHtml))
                    }
                    return loader.shouldInterceptRequest(uri) ?: denied()
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    if (uri.host != "appassets.androidplatform.net" || !uri.path.orEmpty().startsWith(assetPrefix)) return true
                    val target = uri.path.orEmpty().removePrefix(assetPrefix)
                    val index = chapters.indexOfFirst { it.path == target }
                    if (index >= 0) link(index, uri.fragment)
                    return true
                }
                private fun denied() = WebResourceResponse("text/plain", "UTF-8", 403, "Unavailable", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            controller.view = this
            ready = true
        }
    })
    LaunchedEffect(ready, chapter, preferences, spread, viewport) {
        if (!ready || viewport.width <= 0 || viewport.height <= 0) return@LaunchedEffect
        val generation = withContext(Dispatchers.Main.immediate) {
            controller.loading = true
            ++controller.generation
        }
        try {
            val html = withContext(Dispatchers.IO) {
                EpubHtml.build(context, ArchivePaths.destination(directory, chapters[chapter].path), preferences, if (spread) 2 else 1, initialPage, initialFraction, generation,
                    viewport.width / context.resources.displayMetrics.density, viewport.height / context.resources.displayMetrics.density)
            }
            val base = Uri.Builder().scheme("https").authority("appassets.androidplatform.net").appendPath("epub")
                .appendPath(directory.parentFile!!.name).apply { chapters[chapter].path.split('/').forEach(::appendPath) }.appendQueryParameter("reader", generation.toString()).build().toString()
            withContext(Dispatchers.Main.immediate) {
                controller.documentHtml = html.toByteArray(Charsets.UTF_8)
                controller.documentUrl = base
                controller.view?.loadUrl(base)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { withContext(Dispatchers.Main.immediate) { onError("This chapter could not be opened. Try importing the EPUB again.") } }
    }
    DisposableEffect(controller) { onDispose {
        controller.view?.let { web ->
            val destroy = { web.stopLoading(); web.removeJavascriptInterface("NativeReader"); web.destroy() }
            if (Looper.myLooper() == Looper.getMainLooper()) destroy() else main.post { destroy() }
        }
        controller.view = null
        controller.documentHtml = ByteArray(0)
        controller.documentUrl = null
    } }
}

/** Explicit type preserves the annotated API for lint, reflection, and release builds. */
class EpubJavascriptBridge(
    private val controller: EpubController,
    private val main: Handler,
    private val onPosition: (Int, Int) -> Unit,
    private val onTurn: (Boolean) -> Unit,
    private val onBoundary: (Boolean) -> Unit,
    private val onTap: () -> Unit,
) {
    @JavascriptInterface
    fun position(generation: Int, page: Int, count: Int, columns: Int) {
        main.post {
            if (generation == controller.generation && page >= 0 && count in 1..100_000 && page < count && columns in 1..2) {
                controller.loading = false
                onPosition(page, count)
            }
        }
    }

    @JavascriptInterface
    fun turn(generation: Int, forward: Boolean) { main.post { if (generation == controller.generation) onTurn(forward) } }

    @JavascriptInterface
    fun boundary(generation: Int, forward: Boolean) { main.post { if (generation == controller.generation) onBoundary(forward) } }

    @JavascriptInterface
    fun tap(generation: Int) { main.post { if (generation == controller.generation) onTap() } }
}
