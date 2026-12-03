package com.dculus.vesper.analytics

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/** Builds the body of an OpenPanel `POST /track` request (`{"type":"track","payload":{...}}`). */
object OpenPanelPayload {
    /**
     * [installId] null = an anonymous event (only `consent_declined` / `analytics_turned_off`): no profile and no
     * device id, so OpenPanel cannot connect it to anything else.
     */
    fun track(
        event: String,
        properties: Map<String, Any?>,
        installId: String?,
        at: Instant,
        osVersion: String,
    ): String {
        val props =
            buildJsonObject {
                properties.forEach { (key, value) -> value.toJson()?.let { put(key, it) } }
                put("__timestamp", at.toString())
                put("__os", "Android")
                put("__osVersion", osVersion)
                if (installId != null) put("__deviceId", installId)
            }
        val payload =
            buildJsonObject {
                put("name", event)
                if (installId != null) put("profileId", installId)
                put("properties", props)
            }
        return JsonObject(mapOf("type" to JsonPrimitive("track"), "payload" to payload)).toString()
    }

    private fun Any?.toJson(): JsonPrimitive? =
        when (this) {
            null -> null
            is Boolean -> JsonPrimitive(this)
            is Number -> JsonPrimitive(this)
            is Enum<*> -> JsonPrimitive(name.lowercase())
            else -> JsonPrimitive(toString())
        }
}
