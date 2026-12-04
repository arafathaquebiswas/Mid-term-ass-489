package com.cse489.smartlandmarks.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.floor

/**
 * Lenient JSON parsing. PHP backends often send numbers as strings ("23.7"), ints where
 * floats are documented (avg_distance: 0), or nulls. Nothing here throws: unusable rows are
 * dropped and unexpected shapes return null so the caller can report a clean error.
 */
object ApiParsers {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String?): JsonElement? =
        if (text.isNullOrBlank()) null else runCatching { json.parseToJsonElement(text.trim()) }.getOrNull()

    fun errorCode(root: JsonElement?): String? =
        (root as? JsonObject)?.get("error").asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    /** Accepts a bare array (documented) or an object wrapping it under "landmarks"/"data". */
    fun parseLandmarkList(root: JsonElement): List<RemoteLandmark>? {
        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["landmarks"] ?: root["data"]) as? JsonArray
            else -> null
        } ?: return null
        return array.mapNotNull(::parseLandmark)
    }

    fun parseLandmark(element: JsonElement): RemoteLandmark? {
        val obj = element as? JsonObject ?: return null
        val id = obj["id"].asIntOrNull() ?: return null
        val lat = obj["lat"].asDoubleOrNull()?.takeIf { it in -90.0..90.0 }
        val lon = obj["lon"].asDoubleOrNull()?.takeIf { it in -180.0..180.0 }
        val hasCoordinates = lat != null && lon != null
        return RemoteLandmark(
            id = id,
            // Only a neutral label (with the real id) if the server sent no title.
            title = obj["title"].asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled landmark #$id",
            lat = if (hasCoordinates) lat else null,
            lon = if (hasCoordinates) lon else null,
            image = obj["image"].asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() },
            isActive = obj["is_active"].asFlagOrNull() ?: true,
            visitCount = obj["visit_count"].asIntOrNull()?.coerceAtLeast(0),
            avgDistance = obj["avg_distance"].asDoubleOrNull(),
            score = obj["score"].asDoubleOrNull(),
        )
    }

    fun parseJobId(root: JsonElement): Long? = (root as? JsonObject)?.get("job_id").asLongOrNull()

    fun parseJobStatus(root: JsonElement): JobStatus? {
        val obj = root as? JsonObject ?: return null
        val status = obj["status"].asStringOrNull()?.trim()?.lowercase() ?: return null
        return when (status) {
            "done", "completed", "complete", "success" -> JobStatus.Done(obj["distance"].asDoubleOrNull())
            "failed", "error" -> JobStatus.Failed(errorCode(obj) ?: obj["message"].asStringOrNull())
            else -> JobStatus.Pending // "pending" or any in-progress state the server may add
        }
    }

    /** create_landmark answers {"id":"11"} — the id is a string. */
    fun parseCreated(root: JsonElement): CreatedLandmark? {
        val obj = root as? JsonObject ?: return null
        if (errorCode(obj) != null) return null
        return CreatedLandmark(obj["id"].asIntOrNull())
    }

    /** delete/restore answer {"status":"deleted"} / {"status":"restored"}. */
    fun isAcknowledged(root: JsonElement): Boolean = root is JsonObject && errorCode(root) == null
}

internal fun JsonElement?.asPrimitiveOrNull(): JsonPrimitive? = (this as? JsonPrimitive)?.takeUnless { it is JsonNull }

internal fun JsonElement?.asStringOrNull(): String? = asPrimitiveOrNull()?.content

internal fun JsonElement?.asDoubleOrNull(): Double? =
    asPrimitiveOrNull()?.content?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

internal fun JsonElement?.asLongOrNull(): Long? {
    val value = asDoubleOrNull() ?: return null
    return if (value == floor(value) && abs(value) < 9.0E15) value.toLong() else null
}

internal fun JsonElement?.asIntOrNull(): Int? =
    asLongOrNull()?.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()

internal fun JsonElement?.asFlagOrNull(): Boolean? = when (asStringOrNull()?.trim()?.lowercase()) {
    "1", "true", "yes" -> true
    "0", "false", "no" -> false
    else -> null
}
