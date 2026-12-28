package com.dculus.vesper.core.blocking

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Blocking diagnostics. Appends one line per event to `logs/blocking.log` in the app's private files dir.
 *
 * It records which apps were opened, so it stays on the phone: nothing is ever sent. Both apps keep it in every
 * build (they pass `inRelease`), and the person can share it themselves (phone app: Profile; Vesper Kids: Home,
 * Share blocking log), so a failure on a release build can be diagnosed. Without `inRelease` only debuggable builds
 * keep it. [init] runs at app start (and again from the services, a no-op then); nothing is written before it, so
 * JVM tests are unaffected. All file access happens on a background thread (or the caller's, for [tail]).
 */
object BlockingLog {
    private const val MAX_BYTES = 1_000_000L

    /** About 150 KB: well within what a share intent can carry. */
    private const val SHARE_LINES = 2_000
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "blocking-log").apply { isDaemon = true } }

    @Volatile private var appContext: Context? = null
    private var logFile: File? = null

    @Volatile private var inRelease = false

    /** Whether diagnostics are collected: in a debuggable build, or in any build of an app that asked for it. */
    fun isEnabled(context: Context): Boolean =
        inRelease || context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /**
     * Starts the log. [inRelease] keeps it in release builds too; pass it from `Application.onCreate`, which runs
     * before any service of the app calls this without it.
     */
    fun init(
        context: Context,
        inRelease: Boolean = false,
    ) {
        if (appContext != null) return
        if (inRelease) this.inRelease = true
        val app = context.applicationContext
        writer.execute { deleteExternalLog(app) }
        appContext = app.takeIf(::isEnabled)
        if (appContext == null) {
            writer.execute { runCatching { resolve(app).delete() } } // a leftover from an earlier debug build
            return
        }
        log("Log", "---- log started ----")
    }

    /** The newest [lines] lines (small enough to travel in a share intent); null when there is nothing to share. */
    fun tail(lines: Int = SHARE_LINES): String? {
        val app = appContext ?: return null
        return try {
            resolve(app)
                .readLines()
                .takeLast(lines)
                .joinToString("\n")
                .ifEmpty { null }
        } catch (_: java.io.IOException) {
            null
        }
    }

    fun log(
        tag: String,
        message: String,
    ) {
        val app = appContext ?: return
        val line = "${stamp()} $tag: $message\n"
        Log.d("Vesper", "$tag: $message")
        writer.execute {
            try {
                val target = resolve(app)
                if (target.length() > MAX_BYTES) trim(target)
                target.appendText(line)
            } catch (_: java.io.IOException) {
                // Diagnostics must never break blocking.
            }
        }
    }

    /** Keeps the newer half of the file, so the lines just before a reported failure are never all lost. */
    private fun trim(target: File) {
        val lines = target.readLines()
        target.writeText(lines.drop(lines.size / 2).joinToString("\n", postfix = "\n"))
    }

    /** Earlier versions wrote the log to the external files dir; it lists opened apps, so it is removed. */
    internal fun deleteExternalLog(app: Context) {
        runCatching {
            val dir = File(app.getExternalFilesDir(null) ?: return, "logs")
            File(dir, "blocking.log").delete()
            dir.delete() // only succeeds when empty
        }
    }

    @Synchronized
    private fun resolve(app: Context): File =
        logFile ?: File(File(app.filesDir, "logs").apply { mkdirs() }, "blocking.log")
            .also { logFile = it }

    private fun stamp(): String = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}
