package com.dculus.vesper.analytics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What happened to one event. */
enum class SendResult {
    /** Accepted, or rejected for good (a 4xx): either way it leaves the queue. */
    DONE,

    /** Network error or 5xx: keep it and try again later. */
    RETRY,
}

fun interface EventSender {
    suspend fun send(body: String): SendResult
}

/**
 * Posts to OpenPanel through the first-party ingest route on vesper.dculus.com (a Cloudflare Worker that forwards to
 * the self-hosted OpenPanel and drops cookies). OpenPanel accepts the `Website`/`Android app` clients when the Origin
 * is the project's domain; the user agent names the app, so OpenPanel does not take it for a browser or a bot.
 */
class OpenPanelSender(
    private val endpoint: String,
    private val clientId: String,
    private val userAgent: String,
) : EventSender {
    override suspend fun send(body: String): SendResult =
        withContext(Dispatchers.IO) {
            val connection = URL(endpoint).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                connection.doOutput = true
                connection.setRequestProperty("content-type", "application/json")
                connection.setRequestProperty("openpanel-client-id", clientId)
                connection.setRequestProperty("origin", ORIGIN)
                connection.setRequestProperty("user-agent", userAgent)
                connection.outputStream.use { it.write(body.toByteArray()) }
                resultFor(connection.responseCode)
            } catch (
                @Suppress("SwallowedException") e: IOException,
            ) {
                SendResult.RETRY
            } finally {
                connection.disconnect()
            }
        }

    companion object {
        const val ORIGIN = "https://vesper.dculus.com"
        const val ENDPOINT = "$ORIGIN/_e/track"

        /** The OpenPanel `Android app` client of the `vesper` project. Public: it can only write events. */
        const val ANDROID_CLIENT_ID = "71ace596-107b-4821-afbe-d90b3fbbe129"
        private const val TIMEOUT_MILLIS = 15_000

        @Suppress("MagicNumber")
        fun resultFor(code: Int): SendResult =
            when (code) {
                in 200..299 -> SendResult.DONE

                // A redirect that was not followed means the event did not arrive.
                in 300..399, 408, 429 -> SendResult.RETRY

                in 400..499 -> SendResult.DONE

                else -> SendResult.RETRY
            }
    }
}
