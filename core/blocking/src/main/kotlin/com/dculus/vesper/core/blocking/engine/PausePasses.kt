package com.dculus.vesper.core.blocking.engine

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Open" on the pause screen: [pkg][grant] is not asked again for this visit. The visit ends once the app has been
 * out of the front for more than [MAX_AWAY_MS], or at the first time it is left [MAX_VISIT_MS] or later after it
 * began. It never ends while the app is in front.
 *
 * A pass is not a [com.dculus.vesper.core.model.TemporaryAllowance]: it silences the pause and no other rule.
 * Kept in memory only, so a new process just asks again. Time is measured since boot, so a changed clock does not
 * move it.
 */
@Singleton
class PausePasses
    @Inject
    constructor(
        private val monotonic: MonotonicClock,
    ) {
        /** [leftAt] is null while the app is in front. */
        private data class Pass(
            val grantedAt: Long,
            val leftAt: Long?,
        )

        private val passes = ConcurrentHashMap<String, Pass>()

        fun grant(pkg: String) {
            val now = monotonic.elapsedMs()
            // Not in front yet: an app that never arrives loses the pass like one that was left.
            passes[pkg] = Pass(grantedAt = now, leftAt = now)
        }

        /** The app now in front (null: none, or the screen is off). The engine calls this on every evaluation. */
        fun onForeground(pkg: String?) {
            // A share sheet or a picker is part of using the app, not leaving it.
            if (pkg in HELPER_SCREENS) return
            val now = monotonic.elapsedMs()
            for (name in passes.keys) {
                passes.computeIfPresent(name) { _, pass ->
                    when {
                        name != pkg -> pass.copy(leftAt = pass.leftAt ?: now)
                        pass.isOver(now) -> null
                        else -> pass.copy(leftAt = null)
                    }
                }
            }
        }

        fun covers(pkg: String): Boolean = passes[pkg]?.isOver(monotonic.elapsedMs()) == false

        fun clear() {
            passes.clear()
        }

        private fun Pass.isOver(now: Long): Boolean =
            leftAt != null && (now - leftAt > MAX_AWAY_MS || now - grantedAt >= MAX_VISIT_MS)

        companion object {
            const val MAX_AWAY_MS = 60_000L
            const val MAX_VISIT_MS = 15 * 60_000L

            /** System screens an app opens on top of itself: permission dialogs, share sheet, file and photo picker. */
            private val HELPER_SCREENS =
                setOf(
                    "android",
                    "com.android.intentresolver",
                    "com.android.permissioncontroller",
                    "com.google.android.permissioncontroller",
                    "com.android.documentsui",
                    "com.google.android.documentsui",
                    "com.android.providers.media.module",
                    "com.google.android.providers.media.module",
                )
        }
    }
