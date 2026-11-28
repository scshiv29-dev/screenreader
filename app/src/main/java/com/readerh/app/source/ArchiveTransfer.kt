package com.readerh.app.source

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.CancellationException

internal const val MAX_ARCHIVE_BYTES = 1024L * 1024 * 1024
internal class TransferFailure(message: String) : IOException(message)

/** Both network responses and browser-produced files pass through the same byte limits. */
internal class ArchiveSink(file: File, private val expected: Long?, private val limit: Long = MAX_ARCHIVE_BYTES) : Closeable {
    init {
        if (expected != null && expected !in 4..limit) throw TransferFailure("The offered archive is empty or exceeds the 1 GB limit.")
    }
    private val output = file.outputStream().buffered()
    private val signature = byteArrayOf(80, 75, 3, 4)
    var written = 0L
        private set

    fun append(bytes: ByteArray, count: Int = bytes.size) {
        if (written + count > limit || expected != null && written + count > expected) throw TransferFailure("The download exceeds its allowed size.")
        for (i in 0 until minOf(count.toLong(), (4L - written).coerceAtLeast(0)).toInt()) {
            if (bytes[i] != signature[written.toInt() + i]) throw TransferFailure("The site didn't return a ZIP. Check your sign-in and choose its ZIP download.")
        }
        output.write(bytes, 0, count)
        written += count
    }

    fun finish() {
        if (written < 4 || expected != null && written != expected) throw TransferFailure("The download was interrupted. Try the site's Download action again.")
        output.flush()
    }

    override fun close() = output.close()
}

internal class ArchiveHttpTransfer(private val connect: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection }) {
    @Volatile private var stopped = false
    @Volatile private var active: HttpURLConnection? = null

    fun cancel() {
        stopped = true
        active?.let { connection -> Thread { runCatching { connection.disconnect() } }.start() }
    }

    fun fetch(site: String, url: String, file: File, userAgent: String, cookies: (String) -> String?, progress: (Long, Long?) -> Unit) {
        var address = URI(url)
        repeat(6) {
            if (!GalleryLookup.allowedDownload(site, address.toString())) throw TransferFailure("The download moved outside the configured website.")
            val connection = connect(address)
            active = connection
            try {
                checkActive()
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", userAgent)
                if (GalleryLookup.origin(address.toString()) == site) {
                    cookies(address.toString())?.let { connection.setRequestProperty("Cookie", it) }
                    connection.setRequestProperty("Referer", "$site/")
                }
                when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        val next = connection.getHeaderField("Location") ?: throw TransferFailure("The download redirect was incomplete.")
                        address = try { address.resolve(next) } catch (_: IllegalArgumentException) { throw TransferFailure("The website sent an invalid download link.") }
                    }
                    200 -> {
                        val length = connection.contentLengthLong.takeIf { it >= 0 }
                        ArchiveSink(file, length).use { sink ->
                            connection.inputStream.use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    checkActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    sink.append(buffer, count)
                                    progress(sink.written, length)
                                }
                            }
                            checkActive()
                            sink.finish()
                        }
                        return
                    }
                    401, 403 -> throw TransferFailure("The website declined this download. Sign in or complete its checks, then try again.")
                    404, 410 -> throw TransferFailure("This download is no longer available. Open the gallery again for a fresh link.")
                    429 -> throw TransferFailure("The website is limiting downloads. Try again later.")
                    else -> throw TransferFailure("The website couldn't deliver the archive (HTTP ${connection.responseCode}).")
                }
            } finally { active = null; connection.disconnect() }
        }
        throw TransferFailure("The download redirected too many times. Reopen the gallery and try again.")
    }

    private fun checkActive() { if (stopped) throw CancellationException("Download cancelled") }
}
