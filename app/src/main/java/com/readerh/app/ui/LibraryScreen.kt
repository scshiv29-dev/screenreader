package com.readerh.app.ui

// THESIS: a cover-led proofing desk; the next read is the primary action.
// OWN-WORLD: cool Material surfaces, blue action markers, native type and controls.
// STORY: import a local document, find it in its scoped library, resume reading.
// FIRST VIEWPORT: contextual toolbar, reading continuity, search, adaptive covers.
// FORM: proofing desk, grounded candidate 6, direction seed bc8406c9.
// FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, and DESIGN.md

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.readerh.app.ReaderApplication
import com.readerh.app.PrivateDownloadActivity
import android.content.Intent
import com.readerh.app.core.LibraryKind
import com.readerh.app.data.LibraryItem
import com.readerh.app.reader.ImageDecoding
import com.readerh.app.updates.UpdateLinks
import com.readerh.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(model: LibraryViewModel, activity: FragmentActivity, onOpen: (LibraryItem) -> Unit, onSecure: (Boolean) -> Unit) {
    val kind by model.kind.collectAsStateWithLifecycle()
    val allItems by model.items.collectAsStateWithLifecycle()
    val status by model.importStatus.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val unlock by model.unlockRequested.collectAsStateWithLifecycle()
    val unlocked by model.app.privateAccess.unlocked.collectAsStateWithLifecycle()
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var favorites by rememberSaveable(kind) { mutableStateOf(false) }
    var help by remember { mutableStateOf(!model.app.settings.introductionSeen) }
    var privateSettings by remember { mutableStateOf(false) }
    var changingPin by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<LibraryItem?>(null) }
    var pickerKind by remember { mutableStateOf(LibraryKind.BOOKS) }
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> model.import(uris, pickerKind) }
    val private = kind == LibraryKind.PRIVATE && unlocked
    val items = allItems.filter { it.library == kind.name && (!favorites || it.favorite) &&
        (query.isBlank() || "${it.title} ${it.author} ${it.tags} ${it.sourceId ?: ""}".contains(query, ignoreCase = true)) }

    SideEffect { onSecure(private || unlock) }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); model.message.value = null }
    }
    LaunchedEffect(unlocked) { if (!unlocked) { privateSettings = false; changingPin = false } }
    BackHandler(enabled = private) { model.app.privateAccess.lock() }

    fun pick() {
        pickerKind = kind
        picker.launch(if (private) arrayOf("*/*") else arrayOf("application/pdf", "application/epub+zip", "application/zip", "application/octet-stream"))
    }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Text(if (private) "Private library" else "Reader", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("library-title").combinedClickable(onClick = {}, onLongClick = model::requestPrivate, onLongClickLabel = "Open private library"))
            }, actions = {
                if (private) {
                    IconButton(onClick = { activity.startActivity(Intent(activity, PrivateDownloadActivity::class.java)) }, modifier = Modifier.testTag("private-download")) { Icon(Icons.Outlined.Download, "Find and download a gallery") }
                    IconButton(onClick = { privateSettings = true }) { Icon(Icons.Outlined.Settings, "Private library settings") }
                    IconButton(onClick = { model.app.privateAccess.lock() }, modifier = Modifier.testTag("lock-private")) { Icon(Icons.Outlined.Lock, "Lock private library") }
                } else IconButton(onClick = { help = true }) { Icon(Icons.Outlined.Info, "How to use Reader") }
            })
        },
        floatingActionButton = {
            if (status == null) ExtendedFloatingActionButton(onClick = ::pick,
                icon = { Icon(Icons.Outlined.Add, null) }, text = { Text(if (private) "Import archive" else "Import books") },
                modifier = Modifier.testTag(if (private) "import-private" else "import-books"))
        }, snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        if (allItems.none { it.library == kind.name } && status?.library != kind) {
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (private) Icons.Outlined.PhotoLibrary else Icons.AutoMirrored.Outlined.MenuBook, null,
                    modifier = Modifier.size(72.dp).padding(8.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(24.dp))
                Text(if (private) "A library of your own." else "Your next read starts here.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                Text(if (private) "Use the download icon to find a gallery, or import a ZIP or CBZ. Saved pages are available offline."
                    else "Bring a PDF or EPUB into your library. Pick up where you left off, even when you're offline.",
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(120.dp))
            }
        } else LazyVerticalGrid(columns = GridCells.Adaptive(148.dp), modifier = Modifier.fillMaxSize().padding(insets).imePadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (status?.library == kind) item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        Column { Text(status!!.phase, style = MaterialTheme.typography.titleSmall); Text("Document ${status!!.current} of ${status!!.total}", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            val continuing = allItems.firstOrNull { it.library == kind.name && it.lastOpenedAt > 0 }
            if (continuing != null && query.isEmpty() && !favorites) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Continue reading", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    ContinueCard(continuing, model.app.repository.coverFile(continuing), onClick = { onOpen(continuing) })
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (private) "Your collection" else "Your books", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
                        FilterChip(selected = favorites, onClick = { favorites = !favorites }, label = { Text("Favorites") },
                            leadingIcon = { Icon(if (favorites) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, null, Modifier.size(18.dp)) })
                    }
                    OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().testTag("library-search"),
                        singleLine = true, placeholder = { Text(if (private) "Search title, tags, or gallery number" else "Search title or author") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                        shape = RoundedCornerShape(16.dp))
                }
            }
            if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (favorites && query.isEmpty()) "Mark a document as a favorite from its menu." else "No documents match your search.",
                    modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(items, key = { it.id }) { item ->
                LibraryCard(item, model.app.repository.coverFile(item), { onOpen(item) }, { model.favorite(item) }, { deleting = item })
            }
        }
    }

    if (help) AlertDialog(onDismissRequest = { help = false; model.app.settings.introductionSeen = true },
        icon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null) }, title = { Text("Make yourself at home.") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Import PDFs and EPUBs into Books. Everything is copied to this device for offline reading.")
            Text("Press and hold Reader at the top to open your private library. Set an app PIN, then import ZIP or CBZ archives there.")
            Text("In the reader, swipe or drag to turn a page. Tap the page to hide controls. Pinch fixed pages to zoom.")
            HorizontalDivider()
            Text("Reader ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
            Text("Track signed GitHub releases with Obtainium to receive app updates.")
            TextButton(onClick = {
                if (!UpdateLinks.openObtainium(activity)) model.message.value = "Install Obtainium or a browser to set up updates."
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Set up Obtainium updates") }
            TextButton(onClick = {
                if (!UpdateLinks.openReleases(activity)) model.message.value = "Open the repository releases in a browser."
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("View GitHub releases") }
        } }, confirmButton = { TextButton(onClick = { help = false; model.app.settings.introductionSeen = true }) { Text("Got it") } })
    if (unlock) UnlockDialog(model.app, activity, onDismiss = model::dismissUnlock, onUnlocked = model::unlocked)
    if (privateSettings && private) PrivateSettingsDialog(model.app, activity, onDismiss = { privateSettings = false }, onMessage = { model.message.value = it }, onChangePin = { privateSettings = false; changingPin = true })
    if (changingPin && private) UnlockDialog(model.app, activity, onDismiss = { changingPin = false }, onUnlocked = { changingPin = false; model.message.value = "Your app PIN has been updated." }, changingPin = true)
    deleting?.let { item ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Remove this document?") },
            text = { Text("Its imported copy, bookmarks, and reading progress will be removed. Your original file stays where you imported it from.") },
            confirmButton = { TextButton(onClick = { model.delete(item); deleting = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } })
    }
}

@Composable
private fun ContinueCard(item: LibraryItem, cover: File, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(cover, item.format, Modifier.width(92.dp).height(138.dp).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(if (item.format == "EPUB") "Chapter ${item.chapter + 1} of ${item.pageCount}" else "Page ${item.currentPage + 1} of ${item.pageCount}", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth().height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Resume", style = MaterialTheme.typography.labelLarge); Icon(Icons.Outlined.ChevronRight, null) }
            }
        }
    }
}

@Composable
private fun LibraryCard(item: LibraryItem, cover: File, onOpen: () -> Unit, onFavorite: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true })) {
        Box {
            Cover(cover, item.format, Modifier.fillMaxWidth().aspectRatio(2f / 3).clip(RoundedCornerShape(10.dp)))
            if (item.favorite) Icon(Icons.Outlined.Favorite, "Favorite", Modifier.align(Alignment.TopEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)).padding(6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.author.isNotBlank()) Text(item.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (item.format == "EPUB") "EPUB · ${item.pageCount} chapters" else "${if (item.format == "PDF") "PDF" else "Archive"} · ${item.pageCount} pages", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.sourceId != null) Text("#${item.sourceId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.MoreVert, "Document actions") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (item.favorite) "Remove favorite" else "Add favorite") }, onClick = { menu = false; onFavorite() }, leadingIcon = { Icon(Icons.Outlined.FavoriteBorder, null) })
                    DropdownMenuItem(text = { Text("Remove document") }, onClick = { menu = false; onDelete() }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) })
                }
            }
        }
        if (item.lastOpenedAt > 0) LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(3.dp))
    }
}

@Composable
fun Cover(file: File, format: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(null, file.path) { value = withContext(Dispatchers.IO) { runCatching { ImageDecoding.decode({ file.inputStream() }, 400, 600) }.getOrNull() } }
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (format == "ARCHIVE") Icons.Outlined.PhotoLibrary else Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(if (format == "ARCHIVE") "COMIC" else format, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun UnlockDialog(app: ReaderApplication, activity: FragmentActivity, onDismiss: () -> Unit, onUnlocked: () -> Unit, changingPin: Boolean = false) {
    val setup = changingPin || !app.privateAccess.configured
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, icon = { Icon(Icons.Outlined.Lock, null) },
        title = { Text(if (setup) "Set your private PIN" else "Unlock private library") },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (setup) "Choose 4–8 digits. Your private library locks when Reader goes into the background." else "Enter your app PIN to continue.")
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8); error = null }, label = { Text("PIN") },
                singleLine = true, enabled = !busy, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().testTag("private-pin"))
            if (setup) OutlinedTextField(confirmation, { confirmation = it.filter(Char::isDigit).take(8) }, label = { Text("Confirm PIN") },
                singleLine = true, enabled = !busy, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().testTag("private-confirm-pin"))
            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (!setup && app.privateAccess.biometricEnabled) TextButton(onClick = {
                app.privateAccess.authenticateBiometric(activity) { message -> if (message != null) error = message else if (app.privateAccess.isUnlocked()) onUnlocked() }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Outlined.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Use biometrics") }
        } },
        confirmButton = { TextButton(enabled = !busy && pin.length >= 4 && (!setup || pin == confirmation), modifier = Modifier.testTag("unlock-confirm"), onClick = {
            busy = true
            scope.launch {
                try {
                    error = if (setup) { app.privateAccess.setPin(pin); null } else app.privateAccess.verify(pin)
                    if (error == null) onUnlocked()
                } catch (_: Exception) { error = "The PIN could not be saved. Please try again." }
                finally { busy = false }
            }
        }) { Text(if (busy) "Checking…" else if (setup) "Create PIN" else "Unlock") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } })
}

@Composable
private fun PrivateSettingsDialog(app: ReaderApplication, activity: FragmentActivity, onDismiss: () -> Unit, onMessage: (String) -> Unit, onChangePin: () -> Unit) {
    var enabled by remember { mutableStateOf(app.privateAccess.biometricEnabled) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Private library") }, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Biometric unlock", style = MaterialTheme.typography.titleSmall); Text("Use fingerprint or supported face unlock.", style = MaterialTheme.typography.bodySmall) }
                Switch(checked = enabled, enabled = app.privateAccess.biometricAvailable, onCheckedChange = { value ->
                    if (!value) { app.privateAccess.disableBiometrics(); enabled = false }
                    else app.privateAccess.authenticateBiometric(activity, enroll = true) { message ->
                        enabled = app.privateAccess.biometricEnabled
                        if (message != null) onMessage(message)
                    }
                })
            }
            Text("Private screens block screenshots and recent-app previews. The app PIN is separate from your phone's screen lock.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onChangePin) { Text("Change app PIN") }
        } }, confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } })
}
