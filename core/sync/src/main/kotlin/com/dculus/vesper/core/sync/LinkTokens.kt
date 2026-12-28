package com.dculus.vesper.core.sync

import java.net.URI
import java.security.SecureRandom
import java.util.Locale

/**
 * Pure helpers for the one-time link token. The token is the "link code": 8 characters the Kids phone shows as a QR
 * code and as text, and can send to the parent as a web link.
 */
object LinkTokens {
    /** How long a token lives; the rules reject a longer one. */
    const val TTL_MILLIS = 15 * 60 * 1000L

    /** Subtracted from the TTL so a Kids clock that runs a little fast still passes the "<= 5 min" rule. */
    const val CLOCK_SKEW_MARGIN_MILLIS = 5_000L

    /** Crockford base32: no I, L, O or U, so a typed code cannot be misread. */
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LINK_CODE_LENGTH = 8
    private const val LINK_CODE_GROUP = 4
    private const val WEB_HOST = "vesper.dculus.com"
    private const val WEB_PATH = "/l"
    private const val WEB_PREFIX = "https://$WEB_HOST$WEB_PATH#"
    private const val CODE_DIGITS = 6
    private const val CODE_BOUND = 1_000_000
    private const val SCHEME_PREFIX = "vesper://link?t="
    private const val MILLIS_PER_SECOND = 1000L
    private const val SECONDS_PER_MINUTE = 60L

    /** An 8-character link code, or the 22-character token of an older Kids app. */
    private val tokenPattern = Regex("^(?:[$ALPHABET]{$LINK_CODE_LENGTH}|[A-Za-z0-9_-]{22})$")

    /** The stored expiry for a token made at [nowMillis]: whole seconds, with the clock-skew margin taken off. */
    fun expiryFor(nowMillis: Long): Long =
        (nowMillis + TTL_MILLIS - CLOCK_SKEW_MARGIN_MILLIS) / MILLIS_PER_SECOND * MILLIS_PER_SECOND

    /**
     * The name a Kids phone offers as its default: brand and model ("Samsung SM-A155F"). The brand is left out when
     * the model already starts with it (some phones report "Xiaomi 13"), and either part may be missing.
     */
    fun deviceLabel(
        manufacturer: String?,
        model: String?,
    ): String {
        val brand =
            manufacturer.orEmpty().trim().replaceFirstChar { it.uppercase() }
        val name = model.orEmpty().trim()
        return when {
            brand.isEmpty() -> name
            name.isEmpty() -> brand
            name.startsWith(brand, ignoreCase = true) -> name
            else -> "$brand $name"
        }
    }

    /** A new link code: 8 characters, 40 random bits. */
    fun newToken(random: SecureRandom = SecureRandom()): String =
        buildString { repeat(LINK_CODE_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** The 6-digit match code both phones show at the Consent step. */
    fun newCode(random: SecureRandom = SecureRandom()): String =
        random.nextInt(CODE_BOUND).toString().padStart(CODE_DIGITS, '0')

    /** What the QR code encodes. */
    fun uri(token: String): String = "$SCHEME_PREFIX$token"

    /** The web link the Kids phone sends. The code is in the fragment, so it never reaches the web server. */
    fun webLink(token: String): String = "$WEB_PREFIX$token"

    /**
     * The token inside a [webLink], or null for anything else. A query string is ignored: some apps add tracking
     * parameters to the links they pass on.
     */
    fun tokenFromWebLink(link: String): String? {
        val uri = runCatching { URI(link.trim()) }.getOrNull() ?: return null
        val ours = uri.scheme == "https" && uri.rawAuthority == WEB_HOST && uri.rawPath == WEB_PATH
        return if (ours) uri.rawFragment?.let(::normalizeLinkCode) else null
    }

    /**
     * A typed or pasted link code in its stored form, or null when it cannot be one. Case, spaces and hyphens are
     * ignored, and the letters Crockford leaves out are read as the digits they look like.
     */
    fun normalizeLinkCode(input: String): String? {
        val code =
            input
                .filterNot { it.isWhitespace() || it == '-' }
                .uppercase(Locale.ROOT)
                .replace('O', '0')
                .replace('I', '1')
                .replace('L', '1')
        return code.takeIf { it.length == LINK_CODE_LENGTH && it.all(ALPHABET::contains) }
    }

    /** `K7QM-2XPD` for reading aloud; anything that is not a link code is returned unchanged. */
    fun formatLinkCode(token: String): String =
        if (token.length == LINK_CODE_LENGTH) token.chunked(LINK_CODE_GROUP).joinToString("-") else token

    /** The token inside a scanned `vesper://link?t=...` text, or null for anything else. */
    fun tokenFrom(scanned: String): String? =
        scanned
            .trim()
            .takeIf { it.startsWith(SCHEME_PREFIX) }
            ?.removePrefix(SCHEME_PREFIX)
            ?.takeIf { tokenPattern.matches(it) }

    /** `m:ss` for the countdown, never negative, rounded up: 291_200 -> "4:52". */
    fun formatRemaining(millis: Long): String {
        val seconds = (millis.coerceAtLeast(0) + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
        return "${seconds / SECONDS_PER_MINUTE}:${(seconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')}"
    }
}
