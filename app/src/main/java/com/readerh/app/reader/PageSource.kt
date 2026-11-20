package com.readerh.app.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.readerh.app.core.GalleryDescription
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

interface PageSource : AutoCloseable {
    val pageCount: Int
    fun render(index: Int, width: Int, height: Int): Bitmap
}

abstract class CachedPageSource : PageSource {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).coerceIn(8L * 1024 * 1024, 48L * 1024 * 1024).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private var closed = false

    @Synchronized
    final override fun render(index: Int, width: Int, height: Int): Bitmap {
        if (closed) throw IOException("This document is closed.")
        if (index !in 0 until pageCount) throw IOException("This page is outside the document.")
        val w = max(width, 64)
        val h = max(height, 64)
        val key = "$index:$w:$h"
        return cache.get(key) ?: renderUncached(index, w, h).also { cache.put(key, it) }
    }

    protected abstract fun renderUncached(index: Int, width: Int, height: Int): Bitmap
    protected abstract fun closeSource()

    @Synchronized
    final override fun close() {
        if (!closed) {
            closed = true
            cache.evictAll()
            closeSource()
        }
    }
}

class PdfPageSource(file: File) : CachedPageSource() {
    private val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    override val pageCount = renderer.pageCount

    override fun renderUncached(index: Int, width: Int, height: Int): Bitmap = renderer.openPage(index).use { page ->
        var scale = min(width.toFloat() / page.width, height.toFloat() / page.height) * 2f
        val pixels = page.width.toDouble() * page.height * scale * scale
        if (pixels > 8_000_000) scale *= sqrt(8_000_000 / pixels).toFloat()
        val bitmap = Bitmap.createBitmap(max(1, (page.width * scale).toInt()), max(1, (page.height * scale).toInt()), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    }

    override fun closeSource() = renderer.close()
}

class ArchivePageSource(file: File, private val gallery: GalleryDescription) : CachedPageSource() {
    private val zip = ZipFile(file)
    override val pageCount = gallery.pages.size
    override fun renderUncached(index: Int, width: Int, height: Int): Bitmap {
        val entry = zip.getEntry(gallery.pages[index].entry) ?: throw IOException("This page is missing from the archive.")
        return ImageDecoding.decode({ zip.getInputStream(entry) }, width * 2, height * 2)
    }
    override fun closeSource() = zip.close()
}

object ImageDecoding {
    fun decode(open: () -> InputStream, width: Int, height: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("This page image cannot be decoded.")
        var sample = 1
        while (bounds.outWidth / sample > max(width, 64) * 2 || bounds.outHeight / sample > max(height, 64) * 2 ||
            (bounds.outWidth.toLong() / sample) * (bounds.outHeight / sample) > 8_000_000) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("This page image cannot be decoded.")
    }
}
