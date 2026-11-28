package com.readerh.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.webkit.JavaScriptReplyProxy
import com.readerh.app.source.*
import com.readerh.app.ui.ReaderTheme
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PrivateDownloadActivity : FragmentActivity() {
    private val app get() = application as ReaderApplication
    private val preferences by lazy { getSharedPreferences("private_gallery_website", MODE_PRIVATE) }
    private var browser by mutableStateOf<GalleryBrowser?>(null)
    private var offer by mutableStateOf<OfferedArchive?>(null)
    private var problem by mutableStateOf<String?>(null)
    private var progress by mutableStateOf<Progress?>(null)
    private var loading by mutableIntStateOf(100)
    private var savedSite by mutableStateOf("")
    private var transfer: Job? = null
    private var token: String? = null
    private var http: ArchiveHttpTransfer? = null
    private var pipe: BlobPipe? = null

    private data class Progress(val label: String, val bytes: Long = 0, val total: Long? = null)

    private val events = object : BrowserEvents {
        override fun offer(file: OfferedArchive) {
            if (!permitted() || transfer != null || offer != null) return
            if (file.size?.let { it !in 4..MAX_ARCHIVE_BYTES } == true) {
                browser?.discard(); problem = "The offered file is empty or larger than the 1 GB import limit."
            } else offer = file
        }
        override fun blobMessage(token: String, bytes: String?, finished: Boolean, reply: JavaScriptReplyProxy) {
            if (!permitted() || this@PrivateDownloadActivity.token != token) return
            pipe?.receive(bytes, finished) { runOnUiThread {
                if (permitted() && this@PrivateDownloadActivity.token == token) reply.postMessage(token)
            } }
        }
        override fun pageStarting() {
            offer = null
            if (pipe != null) { cancelTransfer(); problem = "The page changed during the download. Open the gallery's ZIP again." }
        }
        override fun pageProgress(value: Int) { loading = value }
        override fun problem(text: String) { if (permitted()) problem = text }
        override fun rendererLost() {
            cancelTransfer(); closeBrowser()
            if (permitted()) problem = "The website window closed. Open the gallery again to retry."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setRecentsScreenshotEnabled(false)
        if (!app.privateAccess.isUnlocked()) { finish(); return }
        enableEdgeToEdge()
        savedSite = preferences.getString("origin", "").orEmpty()
        setContent {
            val unlocked by app.privateAccess.unlocked.collectAsStateWithLifecycle()
            if (!unlocked) LaunchedEffect(Unit) { cancelTransfer(); finish() }
            else ReaderTheme { DownloadScreen() }
        }
    }

    private fun permitted() = app.privateAccess.isUnlocked() && !isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun lookup(query: String, website: String) {
        if (!permitted()) return
        val target = try { GalleryLookup.resolve(query, website) } catch (error: IllegalArgumentException) { problem = error.message; return }
        if (!GalleryBrowser.supported()) { problem = "Update Android System WebView to use a separate, private website session."; return }
        try {
            val session = GalleryBrowser(this, target.origin, events)
            browser = session
            savedSite = target.origin
            preferences.edit().putString("origin", target.origin).apply()
            session.open(target)
        } catch (_: RuntimeException) { closeBrowser(); problem = "Couldn't start the private web session. Update Android System WebView and try again." }
    }

    private fun dismissOffer() { offer = null; browser?.discard() }
    private fun closeBrowser() { offer = null; val old = browser; browser = null; old?.close(); loading = 100 }
    private fun cancelTransfer() {
        token = null
        transfer?.cancel(); pipe?.cancel(); http?.cancel(); browser?.discard()
    }

    private fun save(candidate: OfferedArchive) {
        val session = browser ?: return
        if (!permitted() || offer != candidate || transfer != null) return
        offer = null
        val key = UUID.randomUUID().toString()
        token = key
        val network = if (candidate is OfferedArchive.Link) ArchiveHttpTransfer() else null
        val chunks = if (candidate is OfferedArchive.Blob) BlobPipe() else null
        val agent = session.view.settings.userAgentString
        http = network; pipe = chunks
        progress = Progress("Downloading ZIP", total = candidate.size)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        transfer = lifecycleScope.launch {
            var importing = false
            var lastUpdate = 0L
            val report: (Long, Long?) -> Unit = { bytes, total ->
                val now = SystemClock.elapsedRealtime()
                if (bytes == total || now - lastUpdate >= 200) {
                    lastUpdate = now
                    runOnUiThread { if (token == key) progress = Progress("Downloading ZIP", bytes, total) }
                }
            }
            try {
                val item = withContext(Dispatchers.IO) {
                    PrivateStaging.use(cacheDir) { temp ->
                        when (candidate) {
                            is OfferedArchive.Link -> network!!.fetch(session.site, candidate.url, temp, agent, session::cookie, report)
                            is OfferedArchive.Blob -> {
                                withContext(Dispatchers.Main.immediate) { session.sendBlob(candidate.ticket, key) }
                                chunks!!.writeTo(temp, candidate.size, report)
                            }
                        }
                        currentCoroutineContext().ensureActive()
                        withContext(Dispatchers.Main.immediate) {
                            if (token != key || !permitted()) throw CancellationException()
                            pipe = null
                        }
                        importing = true
                        app.repository.importDownloadedGallery(temp, candidate.galleryId) { phase ->
                            runOnUiThread { if (token == key) progress = Progress(phase) }
                        }
                    }
                }
                if (token == key && permitted()) {
                    startActivity(Intent(this@PrivateDownloadActivity, ReaderActivity::class.java).putExtra(ReaderActivity.ITEM_ID, item.id))
                    finish()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (token == key && permitted()) problem = when {
                    error is TransferFailure -> error.message
                    error is SocketTimeoutException -> "The website timed out. Choose its download again to retry."
                    importing -> "Couldn't import the ZIP. Check that it contains a complete, numbered set of supported images."
                    else -> "The ZIP couldn't be saved. Check your connection and available storage, then try again."
                }
            } finally {
                chunks?.cancel(); session.discard()
                token = null; transfer = null; http = null; pipe = null; progress = null
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    private fun back() {
        val web = browser
        when {
            progress != null -> cancelTransfer()
            offer != null -> dismissOffer()
            web == null -> finish()
            web.view.canGoBack() -> web.view.goBack()
            else -> closeBrowser()
        }
    }

    override fun onStop() {
        if (!isChangingConfigurations && !isFinishing) {
            cancelTransfer(); app.privateAccess.lock(); finish()
        }
        super.onStop()
    }

    override fun onDestroy() { cancelTransfer(); closeBrowser(); super.onDestroy() }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable private fun DownloadScreen() {
        val web = browser
        BackHandler(enabled = web != null) { back() }
        Scaffold(topBar = { TopAppBar(
            title = { Text(web?.site?.removePrefix("https://") ?: "Find a gallery", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = { if (web != null) {
                IconButton(onClick = { web.view.reload() }) { Icon(Icons.Outlined.Refresh, "Reload website") }
                IconButton(onClick = ::closeBrowser) { Icon(Icons.Outlined.Search, "Find another gallery") }
            } },
        ) }) { padding ->
            if (web != null) Column(Modifier.fillMaxSize().padding(padding)) {
                Text("Choose the website’s ZIP download to save it privately.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                if (loading in 0..99) LinearProgressIndicator(progress = { loading / 100f }, modifier = Modifier.fillMaxWidth())
                key(web) { AndroidView(factory = { web.view }, modifier = Modifier.fillMaxSize()) }
            } else {
                var query by remember { mutableStateOf("") }
                var site by remember(savedSite) { mutableStateOf(savedSite) }
                Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Paste a gallery link, enter its number, or search by title.", style = MaterialTheme.typography.bodyLarge)
                    OutlinedTextField(query, { query = it.take(2048) }, label = { Text("Title, number, or gallery link") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { lookup(query, site) }), modifier = Modifier.fillMaxWidth().testTag("gallery-query"))
                    OutlinedTextField(site, { site = it.take(512) }, label = { Text("Website") }, singleLine = true,
                        supportingText = { Text("A full gallery link fills this in for next time.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                    Button(onClick = { lookup(query, site) }, enabled = query.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Find gallery") }
                    Text("Sign in on the website if it asks. Keep this screen open until your ZIP is saved.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (savedSite.isNotBlank()) TextButton(onClick = {
                        try { GalleryBrowser.forget(); preferences.edit().remove("origin").apply(); savedSite = "" }
                        catch (_: RuntimeException) { problem = "Couldn't clear the website session. Close Reader and try again." }
                    }) { Text("Forget website and sign-in") }
                }
            }
        }
        offer?.let { candidate -> AlertDialog(onDismissRequest = ::dismissOffer, title = { Text("Save to Private Library?") },
            text = { Text(candidate.size?.let { "Download ${android.text.format.Formatter.formatFileSize(this, it)} and open the gallery after its pages are checked." } ?: "Download the ZIP and open the gallery after its pages are checked.") },
            confirmButton = { TextButton(onClick = { save(candidate) }) { Text("Save ZIP") } }, dismissButton = { TextButton(onClick = ::dismissOffer) { Text("Cancel") } }) }
        progress?.let { state -> AlertDialog(onDismissRequest = {}, title = { Text(state.label) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.total != null) LinearProgressIndicator(progress = { (state.bytes.toFloat() / state.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(if (state.bytes > 0) "${android.text.format.Formatter.formatFileSize(this@PrivateDownloadActivity, state.bytes)} received" else "Keep this window open.")
            }
        }, confirmButton = { TextButton(onClick = ::cancelTransfer) { Text("Cancel") } }) }
        problem?.let { text -> AlertDialog(onDismissRequest = { problem = null }, title = { Text("Gallery download") }, text = { Text(text) }, confirmButton = { TextButton(onClick = { problem = null }) { Text("OK") } }) }
    }
}
