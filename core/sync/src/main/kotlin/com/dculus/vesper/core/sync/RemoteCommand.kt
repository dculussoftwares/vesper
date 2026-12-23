package com.dculus.vesper.core.sync

import com.dculus.vesper.core.model.MAX_BONUS_MINS

/** The kinds of command a parent can send; the names are the Firestore `type` values the rules accept. */
enum class CommandType {
    BLOCK_APP,
    UNBLOCK_APP,
    START_FOCUS,
    STOP_FOCUS,
    APPROVE_REQUEST,
    DENY_REQUEST,
    SYNC_BLOCKS,
    REMIND_PERMISSION,
    LOCK_ALL,
    UNLOCK_ALL,
    BONUS_TIME,
}

/** A parent to child command with its fixed payload (`users/{uid}/devices/{id}/commands/{cmdId}`). */
sealed interface RemoteCommand {
    val type: CommandType

    /** The Firestore `payload` map; keys match what `firestore.rules` allows for [type]. */
    fun payload(): Map<String, Any>

    data class BlockApp(
        val pkg: String,
    ) : RemoteCommand {
        override val type get() = CommandType.BLOCK_APP

        override fun payload() = mapOf("pkg" to pkg)
    }

    data class UnblockApp(
        val pkg: String,
    ) : RemoteCommand {
        override val type get() = CommandType.UNBLOCK_APP

        override fun payload() = mapOf("pkg" to pkg)
    }

    data class StartFocus(
        val mins: Int,
    ) : RemoteCommand {
        override val type get() = CommandType.START_FOCUS

        override fun payload() = mapOf("mins" to mins)
    }

    data object StopFocus : RemoteCommand {
        override val type get() = CommandType.STOP_FOCUS

        override fun payload() = emptyMap<String, Any>()
    }

    data class ApproveRequest(
        val reqId: String,
        val mins: Int,
    ) : RemoteCommand {
        override val type get() = CommandType.APPROVE_REQUEST

        override fun payload() = mapOf("reqId" to reqId, "mins" to mins)
    }

    data class DenyRequest(
        val reqId: String,
    ) : RemoteCommand {
        override val type get() = CommandType.DENY_REQUEST

        override fun payload() = mapOf("reqId" to reqId)
    }

    data object SyncBlocks : RemoteCommand {
        override val type get() = CommandType.SYNC_BLOCKS

        override fun payload() = emptyMap<String, Any>()
    }

    /** Locks every app except the always-allowed ones until [UnlockAll]; no end time. */
    data object LockAll : RemoteCommand {
        override val type get() = CommandType.LOCK_ALL

        override fun payload() = emptyMap<String, Any>()
    }

    data object UnlockAll : RemoteCommand {
        override val type get() = CommandType.UNLOCK_ALL

        override fun payload() = emptyMap<String, Any>()
    }

    /** [mins] more minutes on today's daily limit, or, with [pkg], on that app (as an approved request). */
    data class BonusTime(
        val mins: Int,
        val pkg: String? = null,
    ) : RemoteCommand {
        override val type get() = CommandType.BONUS_TIME

        override fun payload() =
            buildMap<String, Any> {
                put("mins", mins)
                pkg?.let { put("pkg", it) }
            }
    }

    data class RemindPermission(
        val permission: String,
    ) : RemoteCommand {
        override val type get() = CommandType.REMIND_PERMISSION

        override fun payload() = mapOf("permission" to permission)
    }
}

/** Reads a command back from Firestore data. Null for an unknown type or a payload that does not fit the type. */
@Suppress("CyclomaticComplexMethod")
fun parseCommand(
    type: String?,
    payload: Map<String, Any?>,
): RemoteCommand? {
    val kind = CommandType.entries.firstOrNull { it.name == type } ?: return null
    val p = PayloadReader(payload)
    return when (kind) {
        CommandType.BLOCK_APP -> p.str("pkg")?.let { RemoteCommand.BlockApp(it) }
        CommandType.UNBLOCK_APP -> p.str("pkg")?.let { RemoteCommand.UnblockApp(it) }
        CommandType.START_FOCUS -> p.mins("mins")?.let { RemoteCommand.StartFocus(it) }
        CommandType.STOP_FOCUS -> RemoteCommand.StopFocus
        CommandType.APPROVE_REQUEST -> parseApprove(p)
        CommandType.DENY_REQUEST -> p.str("reqId")?.let { RemoteCommand.DenyRequest(it) }
        CommandType.SYNC_BLOCKS -> RemoteCommand.SyncBlocks
        CommandType.REMIND_PERMISSION -> p.str("permission")?.let { RemoteCommand.RemindPermission(it) }
        CommandType.LOCK_ALL -> RemoteCommand.LockAll
        CommandType.UNLOCK_ALL -> RemoteCommand.UnlockAll
        CommandType.BONUS_TIME -> parseBonus(p)
    }
}

private const val MIN_MINS = 1L
private const val MAX_MINS = 480L

private class PayloadReader(
    private val payload: Map<String, Any?>,
) {
    fun has(key: String) = key in payload

    fun str(key: String) = (payload[key] as? String)?.takeIf { it.isNotBlank() }

    /** A whole number within the 1..480 bounds of `firestore.rules`, or null. */
    fun mins(key: String): Int? {
        val value = payload[key] as? Number ?: return null
        val long = value.toLong()
        return if (value.toDouble() == long.toDouble() && long in MIN_MINS..MAX_MINS) long.toInt() else null
    }
}

private fun parseBonus(p: PayloadReader): RemoteCommand? {
    val mins = p.mins("mins")?.takeIf { it <= MAX_BONUS_MINS }
    val pkg = p.str("pkg")
    // A package that is there but unreadable must not turn into time for the whole phone.
    return if (mins == null || (p.has("pkg") && pkg == null)) null else RemoteCommand.BonusTime(mins, pkg)
}

private fun parseApprove(p: PayloadReader): RemoteCommand? {
    val reqId = p.str("reqId")
    val mins = p.mins("mins")
    return if (reqId != null && mins != null) RemoteCommand.ApproveRequest(reqId, mins) else null
}
