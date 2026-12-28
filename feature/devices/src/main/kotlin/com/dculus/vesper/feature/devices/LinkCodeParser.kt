package com.dculus.vesper.feature.devices

import com.dculus.vesper.core.sync.LinkTokens
import java.net.URI

/** Reads the pairing token out of the QR code the Kids app shows (`vesper://link?t={token}`). */
internal object LinkCodeParser {
    private val WHITESPACE = Regex("\\s+")

    // Only the hyphenated form is picked out of a sentence: an ordinary eight-letter word is not a code.
    private val HYPHENATED = Regex("\\b[0-9A-Za-z]{4}-[0-9A-Za-z]{4}\\b")
    private const val SCHEME = "vesper"
    private const val HOST = "link"
    private const val PARAM = "t"

    // Older Kids apps show 22 base64url characters; allow some slack for format changes.
    private val TOKEN = Regex("[A-Za-z0-9_-]{16,128}")

    /** The token, or null when [raw] is not a Vesper link code. */
    fun parseToken(raw: String): String? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
        val query = uri?.takeIf { it.scheme == SCHEME && it.host == HOST }?.rawQuery
        val token =
            query
                ?.split('&')
                ?.map { it.substringBefore('=') to it.substringAfter('=', "") }
                ?.firstOrNull { it.first == PARAM }
                ?.second
        // An 8-character link code is taken as written; anything longer is an older token.
        return token?.takeIf { LinkTokens.normalizeLinkCode(it) == it || TOKEN.matches(it) }
    }

    /** What was typed or pasted as a link code: the code itself, the web link, or the whole shared message. */
    fun codeFromInput(input: String): String? =
        LinkTokens.normalizeLinkCode(input)
            ?: input.split(WHITESPACE).firstNotNullOfOrNull(LinkTokens::tokenFromWebLink)
            ?: HYPHENATED.find(input)?.let { LinkTokens.normalizeLinkCode(it.value) }
}
