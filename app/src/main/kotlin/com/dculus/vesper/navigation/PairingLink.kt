package com.dculus.vesper.navigation

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dculus.vesper.core.sync.LinkTokens

/**
 * The link code an opened link carries (`https://vesper.dculus.com/l#CODE` or `vesper://link?t=CODE`), or null. The
 * activity is exported, so only the exact forms are read. A replay from the recents list is not a new tap.
 */
internal fun Intent?.linkToken(): String? {
    val link =
        this
            ?.takeIf { it.action == Intent.ACTION_VIEW && it.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 }
            ?.dataString
    return link?.let { LinkTokens.tokenFromWebLink(it) ?: LinkTokens.tokenFrom(it) }
}

private const val STATE_PENDING_LINK = "pending_link"
private const val STATE_OPEN_LINK = "open_link"

/** An opened pairing link the parent has not answered yet; it outlives a sign-in on the way. */
internal class PairingLinks {
    var pending by mutableStateOf<String?>(null)
        private set

    /** [pending] still to be put on screen. */
    var toOpen by mutableStateOf<String?>(null)
        private set

    fun onIntent(intent: Intent?) {
        val token = intent.linkToken() ?: return
        pending = token
        toOpen = token
    }

    /** A new start reads the intent; a recreated activity keeps what was still waiting. */
    fun restore(
        intent: Intent?,
        state: Bundle?,
    ) {
        if (state == null) {
            onIntent(intent)
        } else {
            pending = state.getString(STATE_PENDING_LINK)
            toOpen = state.getString(STATE_OPEN_LINK)
        }
    }

    fun save(state: Bundle) {
        state.putString(STATE_PENDING_LINK, pending)
        state.putString(STATE_OPEN_LINK, toOpen)
    }

    /** The link to show now, if one is waiting; it stays [pending] until [answered]. */
    fun open(): String? {
        toOpen = null
        return pending
    }

    /** [token] was continued or dismissed. A newer link that arrived meanwhile stays. */
    fun answered(token: String) {
        if (pending == token) pending = null
    }
}
