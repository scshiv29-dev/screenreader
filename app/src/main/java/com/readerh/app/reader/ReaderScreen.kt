package com.readerh.app.reader

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.readerh.app.core.LibraryKind
import com.readerh.app.core.PageLayout
import com.readerh.app.core.PageNavigation
import com.readerh.app.core.PageTheme
import com.readerh.app.core.ReadingDirection
import com.readerh.app.ui.ReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class PageImages(val page: Int = -1, val bitmaps: List<Bitmap> = emptyList(), val error: String? = null)
data class PageTurn(val old: Bitmap, val forward: Boolean, val spread: Boolean, val sequence: Long = System.nanoTime())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(document: OpenDocument, model: ReaderViewModel, onExit: () -> Unit) {
    val item = document.item
    val kind = LibraryKind.valueOf(item.library)
    val epub = item.format == "EPUB"
    var page by rememberSaveable(item.id) { mutableIntStateOf(item.currentPage) }
    var chapter by rememberSaveable(item.id) { mutableIntStateOf(item.chapter) }
    var chapterPages by rememberSaveable(item.id) { mutableIntStateOf(item.chapterPageCount.coerceAtLeast(1)) }
    var preferences by remember { mutableStateOf(model.app.settings.read(kind)) }
    var controls by rememberSaveable { mutableStateOf(true) }
    var options by remember { mutableStateOf(false) }
    var tray by remember { mutableStateOf(false) }
    var jump by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var pending by remember { mutableStateOf<PageTurn?>(null) }
    var newSnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var animationReady by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var pendingAnchor by remember { mutableStateOf<String?>(null) }
    val progress = remember { Animatable(0f) }
    val controller = remember(item.id) { EpubController() }
    val density = LocalDensity.current
    val desiredSpread = when (preferences.layout) { PageLayout.SINGLE -> false; PageLayout.SPREAD -> true; PageLayout.AUTO -> size.width / density.density >= 600 }
    val rtl = preferences.direction == ReadingDirection.RIGHT_TO_LEFT
    val background = when (preferences.theme) { PageTheme.PAPER -> Color(0xFFEAEFF7); PageTheme.SEPIA -> Color(0xFFE9DDC5); PageTheme.NIGHT -> Color(0xFF0D121B) }
    val bookmarks by model.app.repository.dao.observeBookmarks(item.id).collectAsStateWithLifecycle(emptyList())
    val bookmarked = bookmarks.any { it.page == page && it.chapter == chapter }
    val images by produceState(PageImages(), document.source, page, size, desiredSpread) {
        val source = document.source ?: return@produceState
        if (size.width <= 0 || size.height <= 0) return@produceState
        val target = page
        value = try {
            withContext(Dispatchers.IO) {
                val indices = PageNavigation.visiblePages(target, source.pageCount, desiredSpread)
                PageImages(target, indices.map { source.render(it, size.width / indices.size, size.height) })
            }
        } catch (error: Exception) { PageImages(target, error = error.message ?: "This page could not be rendered.") }
    }
    val spread = if (epub) desiredSpread else desiredSpread && page > 0 && images.bitmaps.firstOrNull()?.let { it.width < it.height * 1.3f } != false
    val visibleImages = if (spread) images.bitmaps else images.bitmaps.take(1)
    val count = if (epub) chapterPages else item.pageCount
    val canBack = if (epub) chapter > 0 || page > 0 else page > 0
    val canNext = if (epub) chapter < item.pageCount - 1 || page + (if (spread) 2 else 1) < chapterPages else page + (if (spread) 2 else 1) < item.pageCount
    val pageReady = if (epub) !controller.loading else images.page == page && images.bitmaps.isNotEmpty()

    fun capture(forward: Boolean) {
        val old = if (epub) controller.snapshot() else pageSnapshot(visibleImages, size, background.toArgb(), rtl)
        pending = old?.let { PageTurn(it, forward, spread) }
        animationReady = false
        newSnapshot = null
        zoom = 1f; pan = Offset.Zero
    }
    fun move(forward: Boolean) {
        if (pending != null || (forward && !canNext) || (!forward && !canBack)) return
        if (epub) {
            if (controller.loading) return
            capture(forward)
            controller.turn(forward)
        } else {
            capture(forward)
            page = PageNavigation.move(page, item.pageCount, spread, forward)
        }
    }
    fun go(target: Int, targetChapter: Int = chapter, anchor: String? = null) {
        if (pending != null) return
        val destination = if (epub) target else PageNavigation.normalizeForSpread(target, desiredSpread)
        if (targetChapter == chapter && (target == page || destination == page) && anchor == null) { tray = false; jump = false; return }
        pendingAnchor = anchor
        capture(targetChapter > chapter || targetChapter == chapter && target > page)
        if (epub) {
            if (targetChapter != chapter) { chapter = targetChapter; page = target; chapterPages = 1 }
            else controller.go(target)
        } else page = destination
        tray = false; jump = false
    }

    LaunchedEffect(page, chapter, chapterPages) { model.position(page, chapter, chapterPages) }
    LaunchedEffect(desiredSpread) {
        if (!epub) page = PageNavigation.normalizeForSpread(page, desiredSpread)
        pending = null; zoom = 1f; pan = Offset.Zero
    }
    LaunchedEffect(images) {
        if (images.error != null) { failure = images.error; pending = null }
        if (!epub && pending != null && images.page == page && images.bitmaps.isNotEmpty()) {
            newSnapshot = pageSnapshot(visibleImages, size, background.toArgb(), rtl)
            animationReady = true
        }
    }
    LaunchedEffect(pending?.sequence, animationReady) {
        val turn = pending ?: return@LaunchedEffect
        progress.snapTo(0f)
        if (!animationReady) return@LaunchedEffect
        if (preferences.animate && ValueAnimator.areAnimatorsEnabled()) progress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        if (pending?.sequence == turn.sequence) { pending = null; newSnapshot = null; animationReady = false }
    }
    val currentMove by rememberUpdatedState<(Boolean) -> Unit>(::move)
    val currentControls by rememberUpdatedState(controls)
    val currentRtl by rememberUpdatedState(rtl)
    val currentBusy by rememberUpdatedState(pending != null)

    ReaderTheme(dark = preferences.theme == PageTheme.NIGHT) {
        Box(Modifier.fillMaxSize().background(background).safeDrawingPadding()) {
            Box(Modifier.fillMaxSize().padding(top = 56.dp, bottom = 60.dp).clipToBounds().onSizeChanged { size = it }.testTag("reader-page")) {
                if (epub) EpubView(controller, java.io.File(model.app.repository.directory(item), "epub"), document.manifest.epub!!.chapters,
                    chapter, page, if (page < 0 || chapterPages <= 1) -1f else page.toFloat() / (chapterPages - 1), preferences, spread, size,
                    onPosition = { current, total ->
                        page = current; chapterPages = total
                        val anchor = pendingAnchor
                        if (anchor != null) { pendingAnchor = null; controller.anchor(anchor) }
                        else if (pending != null) { newSnapshot = controller.snapshot(); animationReady = true }
                    }, onTurn = ::move, onTap = { controls = !controls },
                    onBoundary = { forward ->
                        val next = chapter + if (forward) 1 else -1
                        if (next in 0 until item.pageCount) { chapter = next; page = if (forward) 0 else -1; chapterPages = 1 }
                        else { pending = null; animationReady = false }
                    }, onChapterLink = { target, anchor ->
                        if (target != chapter) go(0, target, anchor)
                        else anchor?.let(controller::anchor)
                    }, onError = { failure = it; pending = null })
                else Canvas(Modifier.fillMaxSize().semantics {
                    contentDescription = "Page ${page + 1} of ${item.pageCount}"
                    onClick("Show reader controls") { controls = true; true }
                }.pointerInput(item.id) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var distance = Offset.Zero
                        var transformed = false
                        var event: androidx.compose.ui.input.pointer.PointerEvent
                        do {
                            event = awaitPointerEvent()
                            val movement = event.calculatePan()
                            val touches = event.changes.count { it.pressed }
                            if (!currentBusy) {
                                if (touches > 1 || zoom > 1.01f) {
                                    transformed = true
                                    val previous = zoom
                                    zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                                    val center = event.calculateCentroid() - Offset(size.width / 2f, size.height / 2f)
                                    val ratio = zoom / previous
                                    val updated = pan * ratio + center * (1 - ratio) + movement
                                    val maxX = size.width * (zoom - 1) / 2
                                    val maxY = size.height * (zoom - 1) / 2
                                    pan = Offset(updated.x.coerceIn(-maxX, maxX), updated.y.coerceIn(-maxY, maxY))
                                    event.changes.forEach { it.consume() }
                                } else {
                                    distance += movement
                                    if (distance.getDistance() > viewConfiguration.touchSlop) event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        if (!transformed && !currentBusy) {
                            if (abs(distance.x) > 48.dp.toPx() && abs(distance.x) > abs(distance.y)) currentMove(if (currentRtl) distance.x > 0 else distance.x < 0)
                            else if (distance.getDistance() < viewConfiguration.touchSlop) controls = !currentControls
                        }
                    }
                }) {
                    withTransform({ translate(pan.x, pan.y); scale(zoom, zoom, center) }) {
                        drawIntoCanvas { paintPages(it.nativeCanvas, visibleImages, size.width.toFloat(), size.height.toFloat(), background.toArgb(), rtl) }
                    }
                }
                if (!epub && images.bitmaps.isEmpty() && images.error == null) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(); Spacer(Modifier.height(16.dp)); Text("Preparing page…")
                }
                pending?.let { turn ->
                    FlipAnimation(turn.old, newSnapshot, if (animationReady) progress.value else 0f, turn.forward, preferences.forwardTurnsRight, turn.spread)
                }
            }
            if (controls) {
                Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha = .98f), tonalElevation = 2.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onExit) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to library") }
                        Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { model.toggleBookmark(page, chapter, bookmarked) }, modifier = Modifier.testTag("reader-bookmark")) {
                            Icon(if (bookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, if (bookmarked) "Remove bookmark" else "Bookmark this position")
                        }
                        IconButton(onClick = { options = true }) { Icon(Icons.Outlined.Tune, "Reader settings") }
                    }
                }
                Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha = .98f), tonalElevation = 2.dp) {
                    Column {
                        LinearProgressIndicator(progress = { if (epub) ((chapter + (page + 1).toFloat() / chapterPages) / item.pageCount).coerceIn(0f, 1f) else if (count <= 1) 1f else page.toFloat() / (count - 1) }, modifier = Modifier.fillMaxWidth().height(2.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            IconButton(enabled = pageReady && canBack && pending == null, onClick = { move(false) }, modifier = Modifier.testTag("reader-previous")) { Icon(if (rtl) Icons.Outlined.ChevronRight else Icons.Outlined.ChevronLeft, "Previous page") }
                            TextButton(onClick = { jump = true }, enabled = pageReady, modifier = Modifier.weight(1f).testTag("reader-position")) { Text(if (epub && !pageReady) "Loading chapter…" else if (epub) "${page + 1} / $chapterPages · Chapter ${chapter + 1}" else "${page + 1} / ${item.pageCount}") }
                            IconButton(onClick = { tray = true }) { Icon(Icons.Outlined.GridView, if (epub) "Chapters and bookmarks" else "Pages and bookmarks") }
                            IconButton(enabled = pageReady && canNext && pending == null, onClick = { move(true) }, modifier = Modifier.testTag("reader-next")) { Icon(if (rtl) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight, "Next page") }
                        }
                    }
                }
            }
            if (failure != null) AlertDialog(onDismissRequest = { failure = null }, title = { Text("Couldn't show this page") }, text = { Text(failure!!) },
                confirmButton = { TextButton(onClick = { failure = null }) { Text("Dismiss") } }, dismissButton = { TextButton(onClick = onExit) { Text("Back to library") } })
        }
        if (jump) PageJumpDialog(page, count, onDismiss = { jump = false }, onSelect = { go(it) })
        if (tray) NavigationTray(document, bookmarks, chapter, page, onDismiss = { tray = false }, onSelect = { p, c -> go(p, c) })
        if (options) ReaderOptions(preferences, epub, onDismiss = { options = false }, onChange = {
            preferences = it; model.app.settings.save(kind, it)
        }, onFitPage = { zoom = 1f; pan = Offset.Zero; options = false }, onFitWidth = {
            val bitmap = visibleImages.firstOrNull()
            if (bitmap != null && size.height > 0) {
                val w = size.width.toFloat() / visibleImages.size.coerceAtLeast(1)
                val fit = minOf(w / bitmap.width, size.height.toFloat() / bitmap.height)
                zoom = ((w / bitmap.width) / fit).coerceIn(1f, 5f); pan = Offset.Zero
            }
            options = false
        })
    }
}

@Composable
private fun PageJumpDialog(page: Int, count: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    var value by remember { mutableStateOf((page + 1).toString()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Go to page") }, text = {
        OutlinedTextField(value, { value = it.filter(Char::isDigit).take(6) }, label = { Text("Page 1–$count") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }, confirmButton = { TextButton(enabled = value.toIntOrNull()?.let { it in 1..count } == true, onClick = { onSelect(value.toInt() - 1) }) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
