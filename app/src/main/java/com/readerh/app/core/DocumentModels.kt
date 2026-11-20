package com.readerh.app.core

import kotlinx.serialization.Serializable

enum class LibraryKind { BOOKS, PRIVATE }
enum class DocumentFormat { PDF, EPUB, ARCHIVE }
enum class PageLayout { AUTO, SINGLE, SPREAD }
enum class ReadingDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT }
enum class PageTurnMotion { FOLLOW_READING_DIRECTION, LEFT, RIGHT }
enum class PageTheme { PAPER, SEPIA, NIGHT }

@Serializable
data class ArchivePage(val entry: String, val number: Int, val extension: String)

@Serializable
data class GalleryDescription(
    val title: String,
    val author: String = "",
    val sourceId: Long? = null,
    val tags: List<String> = emptyList(),
    val pages: List<ArchivePage>,
)

@Serializable
data class EpubChapter(val path: String, val title: String)

@Serializable
data class EpubPublication(
    val title: String,
    val author: String,
    val chapters: List<EpubChapter>,
    val coverPath: String? = null,
)

@Serializable
data class DocumentManifest(
    val gallery: GalleryDescription? = null,
    val epub: EpubPublication? = null,
)

data class ReaderPreferences(
    val layout: PageLayout = PageLayout.AUTO,
    val direction: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
    val theme: PageTheme = PageTheme.PAPER,
    val textSize: Int = 19,
    val animate: Boolean = true,
    val turnMotion: PageTurnMotion = PageTurnMotion.FOLLOW_READING_DIRECTION,
) {
    val forwardTurnsRight: Boolean
        get() = when (turnMotion) {
            PageTurnMotion.FOLLOW_READING_DIRECTION -> direction == ReadingDirection.RIGHT_TO_LEFT
            PageTurnMotion.LEFT -> false
            PageTurnMotion.RIGHT -> true
        }
}

object PageNavigation {
    fun visiblePages(current: Int, count: Int, spread: Boolean): List<Int> {
        if (count <= 0) return emptyList()
        val first = current.coerceIn(0, count - 1)
        return if (spread && first > 0 && first + 1 < count) listOf(first, first + 1) else listOf(first)
    }

    fun move(current: Int, count: Int, spread: Boolean, forward: Boolean): Int {
        if (count <= 0) return 0
        val step = if (spread && current > 0) 2 else 1
        val next = if (forward) current + step else if (spread && current <= 2) 0 else current - step
        return next.coerceIn(0, count - 1)
    }

    fun normalizeForSpread(page: Int, spread: Boolean): Int =
        if (spread && page > 0 && page % 2 == 0) page - 1 else page
}
