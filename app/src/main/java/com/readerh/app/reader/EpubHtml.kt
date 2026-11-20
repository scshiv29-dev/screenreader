package com.readerh.app.reader

import android.content.Context
import com.readerh.app.core.PageTheme
import com.readerh.app.core.ReaderPreferences
import com.readerh.app.core.ReadingDirection
import java.io.File
import java.util.UUID

object EpubHtml {
    fun build(context: Context, file: File, preferences: ReaderPreferences, columns: Int, page: Int, fraction: Float, generation: Int, viewportWidth: Float, viewportHeight: Float): String {
        val original = file.readText()
        val body = Regex("<body\\b[^>]*>([\\s\\S]*?)</body>", RegexOption.IGNORE_CASE).find(original)?.groupValues?.get(1) ?: original
        val head = Regex("<head\\b[^>]*>([\\s\\S]*?)</head>", RegexOption.IGNORE_CASE).find(original)?.groupValues?.get(1).orEmpty()
        val styles = Regex("<style\\b[^>]*>[\\s\\S]*?</style>|<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(head)
            .map { it.value }.filter { !it.startsWith("<link", true) || it.contains(Regex("rel=[\"']stylesheet[\"']", RegexOption.IGNORE_CASE)) }.joinToString("\n")
        val sanitized = body
            .replace(Regex("<(script|iframe|object|embed|form)\\b[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<(script|iframe|object|embed|form|meta|base)\\b[^>]*?/?>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(href|src)\\s*=\\s*([\"'])\\s*javascript:[\\s\\S]*?\\2", RegexOption.IGNORE_CASE), "$1=\"#\"")
        val nonce = UUID.randomUUID().toString()
        val background = when (preferences.theme) { PageTheme.PAPER -> "#fffefb"; PageTheme.SEPIA -> "#f3e7d0"; PageTheme.NIGHT -> "#171d28" }
        val foreground = if (preferences.theme == PageTheme.NIGHT) "#e5eaf4" else "#202633"
        val accent = if (preferences.theme == PageTheme.NIGHT) "#b2c3ff" else "#3759c7"
        val fontSize = preferences.textSize * context.resources.configuration.fontScale
        val script = context.assets.open("epub-reader.js").bufferedReader().use { it.readText() }
        return """
            <!doctype html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; font-src 'self' data:; script-src 'nonce-$nonce'; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'self'">
            $styles
            <style>
            html,body{margin:0!important;padding:0!important;width:${viewportWidth}px;height:${viewportHeight}px;overflow:hidden!important;background:$background!important;color:$foreground!important;}
            #reader-content{position:absolute;left:24px;top:24px;height:${(viewportHeight - 48).coerceAtLeast(80f)}px;column-fill:auto;box-sizing:border-box;font-family:serif;font-size:${fontSize}px!important;line-height:1.65;overflow:visible;}
            #reader-content p{orphans:3;widows:3;} #reader-content h1,#reader-content h2,#reader-content h3{line-height:1.25;break-after:avoid;}
            #reader-content img,#reader-content svg{max-width:100%!important;max-height:${(viewportHeight - 72).coerceAtLeast(64f)}px!important;object-fit:contain;}
            #reader-content figure,#reader-content table{max-width:100%;break-inside:avoid;}
            #reader-content pre{white-space:pre-wrap;overflow-wrap:anywhere;} #reader-content a{color:$accent;}
            </style></head><body data-width="$viewportWidth" data-height="$viewportHeight" data-columns="$columns" data-page="$page" data-fraction="$fraction" data-generation="$generation" data-direction="${if (preferences.direction == ReadingDirection.RIGHT_TO_LEFT) "rtl" else "ltr"}">
            <main id="reader-content">$sanitized</main><script nonce="$nonce">$script</script></body></html>
        """.trimIndent()
    }
}
