package com.readerh.app.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.readerh.app.core.PageLayout
import com.readerh.app.core.PageTheme
import com.readerh.app.core.PageTurnMotion
import com.readerh.app.core.ReaderPreferences
import com.readerh.app.core.ReadingDirection
import com.readerh.app.data.Bookmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavigationTray(document: OpenDocument, bookmarks: List<Bookmark>, chapter: Int, page: Int, onDismiss: () -> Unit, onSelect: (Int, Int) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val epub = document.item.format == "EPUB"
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Find your place", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        TabRow(tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(if (epub) "Chapters" else "Pages") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Bookmarks") })
        }
        if (tab == 1) {
            if (bookmarks.isEmpty()) Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.BookmarkBorder, null, Modifier.size(36.dp)); Spacer(Modifier.height(16.dp)); Text("Bookmark a page to find it here.")
            } else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp).navigationBarsPadding()) {
                itemsIndexed(bookmarks) { _, bookmark -> ListItem(headlineContent = { Text(bookmark.label) }, modifier = Modifier.clickable { onSelect(bookmark.page, bookmark.chapter) }) }
            }
        } else if (epub) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp).navigationBarsPadding()) {
            itemsIndexed(document.manifest.epub!!.chapters) { index, entry ->
                ListItem(headlineContent = { Text(entry.title) }, supportingContent = { Text("Chapter ${index + 1}") },
                    colors = ListItemDefaults.colors(containerColor = if (index == chapter) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                    modifier = Modifier.clickable { onSelect(0, index) })
            }
        } else LazyVerticalGrid(columns = GridCells.Adaptive(96.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(document.item.pageCount, key = { it }) { index ->
                Column(Modifier.clickable { onSelect(index, 0) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    PageThumbnail(document.source!!, index, Modifier.fillMaxWidth().aspectRatio(2f / 3))
                    Text("${index + 1}", modifier = Modifier.padding(vertical = 8.dp), color = if (index == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PageThumbnail(source: PageSource, index: Int, modifier: Modifier) {
    val bitmap by produceState<Bitmap?>(null, source, index) { value = withContext(Dispatchers.IO) { runCatching { source.render(index, 120, 180) }.getOrNull() } }
    Surface(modifier, color = MaterialTheme.colorScheme.secondaryContainer) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderOptions(value: ReaderPreferences, epub: Boolean, onDismiss: () -> Unit, onChange: (ReaderPreferences) -> Unit, onFitPage: () -> Unit, onFitWidth: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("Make reading yours", style = MaterialTheme.typography.headlineSmall)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Page layout", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PageLayout.entries.forEach { layout ->
                    FilterChip(selected = value.layout == layout, onClick = { onChange(value.copy(layout = layout)) }, label = { Text(when (layout) { PageLayout.AUTO -> "Auto"; PageLayout.SINGLE -> "Single"; PageLayout.SPREAD -> "Spread" }) })
                } }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reading direction", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(value.direction == ReadingDirection.LEFT_TO_RIGHT, { onChange(value.copy(direction = ReadingDirection.LEFT_TO_RIGHT)) }, label = { Text("Left to right") })
                    FilterChip(value.direction == ReadingDirection.RIGHT_TO_LEFT, { onChange(value.copy(direction = ReadingDirection.RIGHT_TO_LEFT)) }, label = { Text("Right to left") })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Page-turn motion", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PageTurnMotion.entries.forEach { motion ->
                    FilterChip(value.turnMotion == motion, { onChange(value.copy(turnMotion = motion)) }, label = {
                        Text(when (motion) { PageTurnMotion.FOLLOW_READING_DIRECTION -> "Match reading"; PageTurnMotion.LEFT -> "Left"; PageTurnMotion.RIGHT -> "Right" })
                    })
                } }
                Text("Controls and page order still follow reading direction.", style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PageTheme.entries.forEach { theme ->
                FilterChip(value.theme == theme, { onChange(value.copy(theme = theme)) }, label = { Text(theme.name.lowercase().replaceFirstChar { it.titlecase() }) })
            } }
            if (epub) {
                Column { Text("Text size · ${value.textSize}", style = MaterialTheme.typography.titleSmall)
                    Slider(value = value.textSize.toFloat(), onValueChange = { onChange(value.copy(textSize = it.toInt())) }, valueRange = 14f..30f, steps = 15) }
            } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onFitPage) { Text("Fit page") }
                OutlinedButton(onClick = onFitWidth) { Text("Fit width") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Page-turn animation", style = MaterialTheme.typography.titleSmall); Text("System animation preferences are respected.", style = MaterialTheme.typography.bodySmall) }
                Switch(checked = value.animate, onCheckedChange = { onChange(value.copy(animate = it)) })
            }
        }
    }
}
