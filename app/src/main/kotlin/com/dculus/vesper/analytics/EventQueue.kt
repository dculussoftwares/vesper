package com.dculus.vesper.analytics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Events waiting to be sent: one JSON request body per line in [file]. Survives process death; holds at most
 * [maxEvents] (the oldest are dropped first, so a phone that is offline for weeks cannot fill the disk).
 */
class EventQueue(
    private val file: File,
    private val maxEvents: Int = DEFAULT_MAX_EVENTS,
) {
    private val mutex = Mutex()

    suspend fun add(body: String) =
        locked {
            val lines = read() + body.replace('\n', ' ')
            write(lines.takeLast(maxEvents))
        }

    /** Up to [n] of the oldest events. */
    suspend fun peek(n: Int): List<String> = locked { read().take(n) }

    /**
     * Removes [sent] (what [peek] returned, once sent). Matches by content, so a [clear] or [add] that happened
     * while they were being sent is kept.
     */
    suspend fun remove(sent: List<String>) =
        locked {
            val left = read().toMutableList()
            sent.forEach { left.remove(it) }
            write(left)
        }

    suspend fun clear() = locked { delete(file) }

    /** Keeps only the events that match [keep]. */
    suspend fun retain(keep: (String) -> Boolean) = locked { write(read().filter(keep)) }

    suspend fun size(): Int = locked { read().size }

    private fun read(): List<String> = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()

    private fun write(lines: List<String>) {
        if (lines.isEmpty()) {
            delete(file)
        } else {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(lines.joinToString("\n", postfix = "\n"))
            if (!tmp.renameTo(file)) throw IOException("could not replace $file")
        }
    }

    /** A queue change that did not reach the disk must not look done (the uploader would send the batch again). */
    private fun delete(target: File) {
        if (!target.delete() && target.exists()) throw IOException("could not delete $target")
    }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    companion object {
        const val DEFAULT_MAX_EVENTS = 1_000
    }
}
