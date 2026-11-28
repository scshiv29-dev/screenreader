package com.readerh.app.source

import java.io.File
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** Only one browser slice can be queued; the producer waits for a disk-write acknowledgement. */
internal class BlobPipe {
    private data class Slice(val base64: String?, val end: Boolean, val acknowledge: () -> Unit)
    private val slices = Channel<Slice>(1)

    fun receive(bytes: String?, end: Boolean, acknowledge: () -> Unit) {
        if (!slices.trySend(Slice(bytes, end, acknowledge)).isSuccess) slices.close(TransferFailure("The website interrupted the ZIP transfer."))
    }
    fun cancel() = slices.cancel()

    suspend fun writeTo(file: File, total: Long, progress: (Long, Long?) -> Unit) {
        ArchiveSink(file, total).use { sink ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val part = withTimeoutOrNull(35_000) { slices.receive() } ?: throw TransferFailure("The website stopped sending the ZIP. Reopen the gallery and try again.")
                if (part.end) { sink.finish(); return }
                val data = part.base64?.takeIf { it.length in 1..131_072 } ?: throw TransferFailure("The website could not finish the ZIP.")
                val decoded = try { Base64.getDecoder().decode(data) } catch (_: IllegalArgumentException) { throw TransferFailure("The website sent an invalid ZIP segment.") }
                sink.append(decoded)
                progress(sink.written, total)
                part.acknowledge()
            }
        }
    }
}

internal object PrivateStaging {
    private val initialized = mutableSetOf<String>()

    @Synchronized private fun allocate(cache: File): File {
        val root = File(cache, "gallery-transfers")
        if (!root.isDirectory && !root.mkdirs()) throw IOException("Private download storage is unavailable.")
        if (initialized.add(root.absolutePath)) root.listFiles { file -> file.isFile && file.extension == "part" }?.forEach { it.delete() }
        return File.createTempFile("archive-", ".part", root)
    }

    suspend fun <T> use(cache: File, block: suspend (File) -> T): T {
        val temp = allocate(cache)
        return try { block(temp) } finally { temp.delete() }
    }
}
