package com.dculus.vesper.analytics

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import timber.log.Timber
import java.io.IOException

/** One way an earlier process of this app ended that no exception handler sees. */
data class ProcessExit(
    val time: Long,
    val record: CrashRecord,
)

/** The system's memory of how earlier processes ended (Android 11 and up). */
interface ExitHistory {
    /** Lets the system remember which version this process is, for [after] on a later start. */
    fun remember()

    /** ANRs, native crashes and low-memory kills newer than [time], oldest first. */
    fun after(time: Long): List<ProcessExit>
}

/** Below Android 11. */
object NoExitHistory : ExitHistory {
    override fun remember() = Unit

    override fun after(time: Long): List<ProcessExit> = emptyList()
}

@RequiresApi(Build.VERSION_CODES.R)
class SystemExitHistory(
    private val context: Context,
    private val versionName: String,
    private val versionCode: Int,
) : ExitHistory {
    private val activityManager get() = context.getSystemService(ActivityManager::class.java)

    override fun remember() {
        activityManager.setProcessStateSummary("$versionName|$versionCode".toByteArray())
    }

    override fun after(time: Long): List<ProcessExit> =
        activityManager
            .getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXITS)
            .filter { it.timestamp > time }
            .mapNotNull(::toExit)
            .sortedBy { it.time }

    private fun toExit(info: ApplicationExitInfo): ProcessExit? {
        val kind = ProcessExits.kind(info.reason, info.importance) ?: return null
        val version =
            info.processStateSummary
                ?.decodeToString()
                .orEmpty()
                .split('|')
        return ProcessExit(
            info.timestamp,
            CrashRecord(
                kind = kind,
                exceptions = emptyList(),
                frames = if (kind == CrashKind.ANR) anrFrames(info) else emptyList(),
                versionName = version.first().ifEmpty { "unknown" },
                versionCode = version.getOrNull(1)?.toIntOrNull(),
            ),
        )
    }

    private fun anrFrames(info: ApplicationExitInfo): List<String> =
        try {
            info.traceInputStream
                ?.bufferedReader()
                ?.use { ProcessExits.mainThreadFrames(it.lineSequence()) }
                .orEmpty()
        } catch (e: IOException) {
            Timber.w(e, "no ANR trace")
            emptyList()
        }

    private companion object {
        const val MAX_EXITS = 16
    }
}

/** The pure part of [SystemExitHistory]. */
object ProcessExits {
    private val FRAME = Regex("""^\s+at ([\w$.]+)\.([^.\s(]+)\((?:[^:)]*)(?::(\d+))?\)""")

    /**
     * Null for every other way to end. Java crashes are left to [CrashRecords], so none is counted twice. A
     * low-memory kill counts only if the process was doing something: dropping a cached app is normal Android.
     */
    fun kind(
        reason: Int,
        importance: Int,
    ): CrashKind? =
        when (reason) {
            ApplicationExitInfo.REASON_ANR -> {
                CrashKind.ANR
            }

            ApplicationExitInfo.REASON_CRASH_NATIVE -> {
                CrashKind.NATIVE
            }

            ApplicationExitInfo.REASON_LOW_MEMORY -> {
                CrashKind.LOW_MEMORY.takeIf { importance <= RunningAppProcessInfo.IMPORTANCE_SERVICE }
            }

            else -> {
                null
            }
        }

    /** Our frames of the main thread in an ANR trace. Every other line of the trace is ignored. */
    fun mainThreadFrames(trace: Sequence<String>): List<String> =
        CrashRecord.cap(
            trace
                .dropWhile { !it.startsWith("\"main\"") }
                .takeWhile { it.isNotBlank() }
                .mapNotNull { FRAME.find(it) }
                .mapNotNull {
                    val (className, method, line) = it.destructured
                    CrashRecord.frame(className, method, line.toIntOrNull() ?: 0)
                },
        )
}
