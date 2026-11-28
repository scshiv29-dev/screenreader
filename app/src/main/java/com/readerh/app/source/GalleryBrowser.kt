package com.readerh.app.source

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ProfileStore
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

internal sealed interface OfferedArchive {
    val size: Long?
    val galleryId: Long?
    data class Link(val url: String, override val size: Long?, override val galleryId: Long?) : OfferedArchive
    data class Blob(val ticket: String, override val size: Long, override val galleryId: Long?) : OfferedArchive
}

internal interface BrowserEvents {
    fun offer(file: OfferedArchive)
    fun blobMessage(token: String, bytes: String?, finished: Boolean, reply: JavaScriptReplyProxy)
    fun pageStarting()
    fun pageProgress(value: Int)
    fun problem(text: String)
    fun rendererLost()
}

/** Dedicated website profile; the offline EPUB WebView never receives this origin or messaging port. */
@SuppressLint("SetJavaScriptEnabled")
internal class GalleryBrowser(context: Context, val site: String, private val events: BrowserEvents) {
    val view = WebView(context)
    private var closed = false
    private val messageScript = context.assets.open("gallery-download.js").bufferedReader().use { it.readText() }
    private val cookieStore: android.webkit.CookieManager

    init {
        check(supported()) { "Update Android System WebView to use private website downloads." }
        WebViewCompat.setProfile(view, PROFILE)
        cookieStore = WebViewCompat.getProfile(view).cookieManager
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
        }
        view.isSaveEnabled = false
        view.importantForContentCapture = android.view.View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        val scriptAtStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        WebViewCompat.addWebMessageListener(view, "ReaderFilePort", setOf(site)) { _, message, origin, mainFrame, reply ->
            if (!closed && mainFrame && GalleryLookup.origin(origin.toString()) == site && message.type == WebMessageCompat.TYPE_STRING) {
                val text = message.data.orEmpty()
                if (text.length <= 131_160) {
                    val parts = text.split(':', limit = 3)
                    when (parts.first()) {
                        "offer" -> {
                            val ticket = parts.getOrNull(1).orEmpty()
                            val size = parts.getOrNull(2)?.toLongOrNull()
                            if (ticket.matches(Regex("[0-9]{1,12}")) && size != null) events.offer(OfferedArchive.Blob(ticket, size, currentId()))
                        }
                        "data", "done", "fail" -> if (parts.size >= 2) events.blobMessage(parts[1], parts.getOrNull(2), parts[0] == "done", reply)
                        "unavailable" -> events.problem("The page could not supply its ZIP. Reopen the gallery and choose Download again.")
                    }
                }
            }
        }
        if (scriptAtStart) WebViewCompat.addDocumentStartJavaScript(view, messageScript, setOf(site))
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) { if (!closed) events.pageProgress(newProgress) }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return request.url.scheme !in setOf("https", "about", "blob", "data")
                val url = request.url.toString()
                if (url.startsWith("blob:$site/")) {
                    if (GalleryLookup.origin(view.url.orEmpty()) == site) view.evaluateJavascript("window.ReaderArchive?.offer(${JSONObject.quote(url)})", null)
                    return true
                }
                if (GalleryLookup.origin(url) == site) return false
                if (GalleryLookup.allowedDownload(site, url) && request.url.path.orEmpty().lowercase().let { it.endsWith(".zip") || it.endsWith(".cbz") }) {
                    events.offer(OfferedArchive.Link(url, null, currentId()))
                } else events.problem("This link leaves the configured website. Choose the gallery's ZIP download instead.")
                return true
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (closed) return
                if (GalleryLookup.origin(url) != site) { view.stopLoading(); events.rendererLost(); return }
                events.pageStarting()
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (!closed && !scriptAtStart && GalleryLookup.origin(url) == site) view.evaluateJavascript(messageScript, null)
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!closed && request.isForMainFrame) events.problem("The website didn't load. Check the connection and tap Reload.")
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!closed) events.rendererLost()
                return true
            }
        }
        view.setDownloadListener { address, _, _, mime, length ->
            if (closed || GalleryLookup.origin(view.url.orEmpty()) != site) return@setDownloadListener
            when {
                address.startsWith("blob:$site/") -> view.evaluateJavascript("window.ReaderArchive?.offer(${JSONObject.quote(address)})", null)
                !GalleryLookup.allowedDownload(site, address) -> events.problem("This download is outside the configured website.")
                mime.equals("application/x-bittorrent", true) || Uri.parse(address).path.orEmpty().endsWith(".torrent", true) -> events.problem("This is a torrent link. Choose the website's ZIP download.")
                else -> events.offer(OfferedArchive.Link(address, length.takeIf { it > 0 }, currentId()))
            }
        }
    }

    private fun currentId(): Long? = GalleryLookup.galleryId(view.url)
    fun open(target: GalleryTarget) { require(target.origin == site); view.loadUrl(target.url) }
    fun cookie(url: String): String? = if (GalleryLookup.origin(url) == site) cookieStore.getCookie(url) else null
    fun sendBlob(ticket: String, token: String) = view.evaluateJavascript("window.ReaderArchive?.send(${JSONObject.quote(ticket)},${JSONObject.quote(token)})", null)
    fun discard() { if (!closed) view.evaluateJavascript("window.ReaderArchive?.discard()", null) }
    fun close() {
        if (closed) return
        closed = true
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    companion object {
        private const val PROFILE = "PrivateGallerySource"
        fun supported() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        fun forget() {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val store = ProfileStore.getInstance()
                if (PROFILE in store.allProfileNames) store.deleteProfile(PROFILE)
            }
        }
    }
}
