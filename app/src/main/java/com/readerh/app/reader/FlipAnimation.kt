package com.readerh.app.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun paintPages(canvas: Canvas, bitmaps: List<Bitmap>, width: Float, height: Float, background: Int, rightToLeft: Boolean) {
    canvas.drawColor(background)
    val ordered = if (rightToLeft && bitmaps.size > 1) bitmaps.reversed() else bitmaps
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val gap = if (ordered.size > 1) 8f else 0f
    val available = (width - gap * (ordered.size - 1)) / ordered.size.coerceAtLeast(1)
    ordered.forEachIndexed { index, bitmap ->
        val scale = minOf(available / bitmap.width, height / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val x = index * (available + gap) + (available - w) / 2
        val y = (height - h) / 2
        canvas.drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), paint)
    }
}

fun pageSnapshot(bitmaps: List<Bitmap>, size: IntSize, background: Int, rtl: Boolean): Bitmap? {
    if (bitmaps.isEmpty() || size.width <= 0 || size.height <= 0) return null
    return Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).also { paintPages(Canvas(it), bitmaps, size.width.toFloat(), size.height.toFloat(), background, rtl) }
}

/** A physical leaf rotates around its binding. Spread turns reveal the facing page on the reverse. */
@Composable
fun FlipAnimation(old: Bitmap, new: Bitmap?, progress: Float, forward: Boolean, turnsRight: Boolean, spread: Boolean, modifier: Modifier = Modifier) {
    val left = if (forward) turnsRight else !turnsRight
    val phase = progress.coerceIn(0f, 1f)
    val frontHalf = if (spread) crop(old, left) else old
    val reverseHalf = if (spread && new != null) crop(new, !left) else frontHalf
    BoxWithConstraints(modifier.fillMaxSize()) {
        val leafWidth = if (spread) maxWidth / 2 else maxWidth
        if (spread) ComposeCanvas(Modifier.fillMaxSize()) {
            val staticLeft = !left
            val x = if (staticLeft) 0 else old.width / 2
            drawImage(old.asImageBitmap(), srcOffset = androidx.compose.ui.unit.IntOffset(x, 0),
                srcSize = IntSize(old.width / 2, old.height),
                dstOffset = androidx.compose.ui.unit.IntOffset(if (staticLeft) 0 else size.width.toInt() / 2, 0),
                dstSize = IntSize(size.width.toInt() / 2, size.height.toInt()))
        }
        ComposeCanvas(Modifier.fillMaxSize()) {
            val darkness = sin(PI * phase).toFloat() * .22f
            val hinge = if (spread) size.width / 2 else if (left) size.width else 0f
            val movingEdge = hinge + (if (left) -1 else 1) * (if (spread) size.width / 2 else size.width) * cos(PI * phase).toFloat()
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = darkness), Color.Transparent), movingEdge - 24.dp.toPx(), movingEdge + 24.dp.toPx()))
        }
        Box(Modifier.offset(x = if (spread && !left) leafWidth else 0.dp).width(leafWidth).fillMaxHeight().graphicsLayer {
            rotationY = (if (left) 180f else -180f) * phase
            transformOrigin = TransformOrigin(if (left) 1f else 0f, .5f)
            cameraDistance = 24f * density
            clip = true
        }) {
            Image((if (phase < .5f) frontHalf else reverseHalf).asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { if (phase >= .5f) rotationY = 180f }, contentScale = ContentScale.FillBounds)
            ComposeCanvas(Modifier.fillMaxSize()) {
                drawRect(Color.Black.copy(alpha = sin(PI * phase).toFloat() * .12f))
            }
        }
    }
}

@Composable
private fun crop(bitmap: Bitmap, left: Boolean): Bitmap = androidx.compose.runtime.remember(bitmap, left) {
    Bitmap.createBitmap(bitmap, if (left) 0 else bitmap.width / 2, 0, bitmap.width / 2, bitmap.height)
}
