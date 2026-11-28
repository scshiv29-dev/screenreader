package com.readerh.app.source

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

internal data class GalleryTarget(val origin: String, val url: String)

/** Store only the origin. Gallery numbers, titles, and navigation history are session-local. */
internal object GalleryLookup {
    private val gallery = Regex("/g/([0-9]{1,18})/?")
    private val hostName = Regex("(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,63}")

    fun origin(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.port !in setOf(-1, 443) ||
            !hostName.matches(host) || host.endsWith(".localhost") || host.endsWith(".local") || host == "appassets.androidplatform.net") return null
        return "https://$host"
    }

    fun galleryId(url: String?): Long? = url?.let { runCatching { URI(it).rawPath }.getOrNull() }
        ?.let { gallery.matchEntire(it) }?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }

    fun resolve(input: String, website: String): GalleryTarget {
        val text = input.trim()
        require(text.isNotEmpty() && text.length <= 2048) { "Enter a gallery link, number, or title." }
        if (text.contains("://") || text.startsWith("//")) {
            val site = origin(text) ?: throw IllegalArgumentException("Use a complete HTTPS gallery link.")
            val id = galleryId(text) ?: throw IllegalArgumentException("Use a gallery link ending in /g/number/.")
            return GalleryTarget(site, "$site/g/$id/")
        }
        val address = website.trim().let { if (it.contains("://")) it else "https://$it" }
        val site = origin(address) ?: throw IllegalArgumentException("Set the gallery website or paste a complete gallery link first.")
        require(URI(address).rawPath.orEmpty() in setOf("", "/") && URI(address).rawQuery == null && URI(address).rawFragment == null) {
            "Enter just the website address in the Website field."
        }
        val code = text.removePrefix("#")
        if (code.all { it in '0'..'9' }) {
            val id = code.takeIf { it.length in 1..18 }?.toLongOrNull()?.takeIf { it > 0 }
                ?: throw IllegalArgumentException("Enter a positive gallery number.")
            return GalleryTarget(site, "$site/g/$id/")
        }
        require(text.length <= 256 && text.none(Char::isISOControl)) { "Enter a title up to 256 characters long." }
        return GalleryTarget(site, "$site/search/?q=${URLEncoder.encode(text, "UTF-8")}")
    }

    /** Signed CDN links on this site's subdomains may be used, but never receive the site's cookies. */
    fun allowedDownload(site: String, address: String): Boolean {
        val destination = origin(address) ?: return false
        return destination == site || destination.removePrefix("https://").endsWith(".${site.removePrefix("https://")}")
    }
}
