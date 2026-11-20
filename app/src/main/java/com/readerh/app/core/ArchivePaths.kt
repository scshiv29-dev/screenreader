package com.readerh.app.core

import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.Comparator

object ArchivePaths {
    fun normalize(path: String): String {
        val value = path.replace('\\', '/')
        if (value.startsWith('/') || value.contains(':') || value.contains('\u0000')) {
            throw IOException("The archive contains an invalid file path.")
        }
        val parts = mutableListOf<String>()
        value.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) throw IOException("The archive contains a path outside the document.") else parts.removeAt(parts.lastIndex)
                else -> parts += part
            }
        }
        return parts.joinToString("/")
    }

    fun resolve(baseFile: String, href: String): String {
        val clean = href.substringBefore('#').substringBefore('?')
        val decoded = URLDecoder.decode(clean.replace("+", "%2B"), "UTF-8")
        if (decoded.startsWith('/') || decoded.contains(':')) throw IOException("The EPUB references an external resource.")
        val parent = baseFile.substringBeforeLast('/', "")
        return normalize(if (parent.isEmpty()) decoded else "$parent/$decoded")
    }

    fun destination(root: File, path: String): File {
        val normalized = normalize(path)
        if (normalized.isBlank()) throw IOException("The archive contains an empty file path.")
        val file = File(root, normalized).canonicalFile
        if (!file.path.startsWith(root.canonicalPath + File.separator)) {
            throw IOException("The archive contains a path outside the document.")
        }
        return file
    }
}

/** Numeric chunks compare by magnitude, without integer overflow or deduplicating equal-looking names. */
object NaturalOrder : Comparator<String> {
    private val chunks = Regex("[0-9]+|[^0-9]+")

    override fun compare(left: String, right: String): Int {
        val a = chunks.findAll(left).map { it.value }.toList()
        val b = chunks.findAll(right).map { it.value }.toList()
        for (i in 0 until minOf(a.size, b.size)) {
            val x = a[i]
            val y = b[i]
            val comparison = if (x.first().isDigit() && y.first().isDigit()) {
                val nx = x.trimStart('0').ifEmpty { "0" }
                val ny = y.trimStart('0').ifEmpty { "0" }
                nx.length.compareTo(ny.length).takeIf { it != 0 } ?: nx.compareTo(ny)
            } else x.compareTo(y, ignoreCase = true)
            if (comparison != 0) return comparison
        }
        return a.size.compareTo(b.size).takeIf { it != 0 } ?: left.compareTo(right)
    }
}
