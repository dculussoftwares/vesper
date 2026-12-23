package com.dculus.vesper.analytics

import android.content.Context
import java.io.File
import java.time.Clock

/** How the process went wrong. The lowercase name is the `kind` property of `app_crash`. */
enum class CrashKind { CRASH, ANR, NATIVE, LOW_MEMORY }

/**
 * Everything a crash report says: exception class names and our own stack frames. Never an exception message, which
 * can hold package names or typed text.
 */
data class CrashRecord(
    val kind: CrashKind,
    val exceptions: List<String>,
    val frames: List<String>,
    val versionName: String,
    val versionCode: Int?,
) {
    /** What makes two reports "the same" for the once-a-day limit. */
    val signature: String get() = "$kind|${exceptions.joinToString(",")}|${frames.joinToString(";")}"

    companion object {
        private const val OWN_PACKAGE = "com.dculus.vesper."
        private const val MAX_EXCEPTIONS = 5
        private const val MAX_FRAMES = 5
        private const val MAX_LENGTH = 150

        fun of(
            error: Throwable,
            versionName: String,
            versionCode: Int,
        ): CrashRecord {
            val chain = generateSequence(error) { it.cause }.take(MAX_EXCEPTIONS).toList()
            // The root cause says the most, so its frames go first.
            val frames =
                chain
                    .asReversed()
                    .asSequence()
                    .flatMap { it.stackTrace.asSequence() }
                    .mapNotNull { frame(it.className, it.methodName, it.lineNumber) }
            return CrashRecord(
                kind = CrashKind.CRASH,
                exceptions = chain.map { it.javaClass.name.take(MAX_LENGTH) },
                frames = cap(frames),
                versionName = versionName,
                versionCode = versionCode,
            )
        }

        /** A frame the way R8 `retrace` reads it, or null when it is not our code. */
        fun frame(
            className: String,
            method: String,
            line: Int,
        ): String? =
            if (className.startsWith(OWN_PACKAGE)) {
                "$className.$method(SourceFile:${line.coerceAtLeast(0)})".take(MAX_LENGTH)
            } else {
                null
            }

        fun cap(frames: Sequence<String>): List<String> = frames.distinct().take(MAX_FRAMES).toList()
    }
}

/**
 * The on-phone side of crash reports, in two small files. The marker exists only while the person shares stats; it
 * holds the time up to which process exits have been looked at, so nothing from before the "yes" is ever reported.
 * The pending file holds one crash until the next start. No marker means nothing is written.
 *
 * Plain synchronous files, not DataStore: [record] runs while the process is dying.
 */
class CrashRecords(
    private val dir: File,
    private val versionName: String,
    private val versionCode: Int,
) {
    // Named after the consent text: a "yes" to an older text does not switch recording on.
    private val marker = File(dir, "crash-optin-${AnalyticsStore.CONSENT_TEXT_VERSION}")
    private val pendingFile = File(dir, "crash-pending")

    /** Records uncaught exceptions, then hands each to the handler that was there before (which ends the process). */
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                record(error)
            } finally {
                previous?.uncaughtException(thread, error)
            }
        }
    }

    /** Never throws. The first crash waits for its turn: a later one does not replace it. */
    @Suppress("TooGenericExceptionCaught", "SwallowedException") // a second failure here would hide the crash
    fun record(error: Throwable) {
        try {
            if (!marker.exists() || pendingFile.exists()) return
            val record = CrashRecord.of(error, versionName, versionCode)
            val lines =
                listOf(record.versionName, "${record.versionCode}", record.exceptions.joinToString(",")) +
                    record.frames
            val tmp = File(dir, "crash-pending.tmp")
            tmp.writeText(lines.joinToString("\n"))
            tmp.renameTo(pendingFile)
        } catch (e: Throwable) {
            // Nothing safe to do: the report is lost, the crash goes on to the system.
        }
    }

    /** Sharing is on: start recording, from [now] unless it already was. */
    @Synchronized
    fun allow(now: Long) {
        if (marker.exists()) return
        dir.mkdirs()
        pendingFile.delete()
        marker.writeText("$now")
    }

    /** Sharing is off: stop recording and forget what was recorded. */
    @Synchronized
    fun forbid() {
        dir.listFiles { file -> file.name.startsWith("crash-") }?.forEach { it.delete() }
    }

    /** The time up to which process exits are done with, or null when sharing is off. */
    @Synchronized
    fun since(): Long? = if (marker.exists()) marker.readText().toLongOrNull() ?: Long.MAX_VALUE else null

    /** Exits up to [time] are done with. Does nothing once sharing is off. */
    @Synchronized
    fun advance(time: Long) {
        val current = since() ?: return
        if (time > current) marker.writeText("$time")
    }

    /** The crash recorded by an earlier run, or null. */
    fun pending(): CrashRecord? {
        val lines = if (pendingFile.exists()) pendingFile.readLines() else emptyList()
        if (lines.size < HEADER_LINES) return null
        val (name, code, exceptions) = lines
        return CrashRecord(CrashKind.CRASH, exceptions.split(","), lines.drop(HEADER_LINES), name, code.toIntOrNull())
    }

    fun clearPending() {
        pendingFile.delete()
    }

    companion object {
        private const val HEADER_LINES = 3

        fun of(
            context: Context,
            versionName: String,
            versionCode: Int,
        ): CrashRecords = CrashRecords(File(context.noBackupFilesDir, "analytics"), versionName, versionCode)
    }
}
