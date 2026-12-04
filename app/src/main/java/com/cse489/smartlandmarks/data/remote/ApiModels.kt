package com.cse489.smartlandmarks.data.remote

/** A landmark as received from get_landmarks, after lenient parsing. */
data class RemoteLandmark(
    val id: Int,
    val title: String,
    val lat: Double?,
    val lon: Double?,
    val image: String?,
    val isActive: Boolean,
    /** null when the server did not send it — never replaced by an invented value. */
    val visitCount: Int?,
    val avgDistance: Double?,
    /** null when the server did not send it — never replaced by an invented value. */
    val score: Double?,
)

sealed interface JobStatus {
    data object Pending : JobStatus
    data class Done(val distance: Double?) : JobStatus
    data class Failed(val reason: String?) : JobStatus
}

data class CreatedLandmark(val id: Int?)

sealed class ApiError {
    /** Worth retrying later (connectivity or server trouble) rather than failing permanently. */
    abstract val isTransient: Boolean
    abstract fun userMessage(): String

    data object InvalidKey : ApiError() {
        override val isTransient = false
        override fun userMessage() =
            "The server says this key is invalid or expired. Check it in Settings."
    }

    /** HTTP 403 with a reason other than the key (e.g. the server does not allow this action). */
    data class Forbidden(val code: String?) : ApiError() {
        override val isTransient = false
        override fun userMessage() =
            "The server refused this request" + (code?.let { " ($it)." } ?: " (HTTP 403, no reason given). Please try again later.")
    }

    data class NotFound(val code: String?) : ApiError() {
        override val isTransient = false
        override fun userMessage() = when (code) {
            "landmark_not_found" -> "This landmark no longer exists on the server."
            "job_not_found" -> "The server has no record of this visit."
            null -> "The server could not find what was requested."
            else -> "Not found on the server ($code)."
        }
    }

    data class BadRequest(val code: String?) : ApiError() {
        override val isTransient = false
        override fun userMessage() = "The server rejected the request" + (code?.let { ": $it" } ?: ".")
    }

    data class Server(val httpCode: Int, val code: String?) : ApiError() {
        override val isTransient = true
        override fun userMessage() = "The server had a problem. Please try again later."
    }

    data class Network(val detail: String?) : ApiError() {
        override val isTransient = true
        override fun userMessage() = "Can't reach the server. Check your internet connection."
    }

    data class Unexpected(val detail: String) : ApiError() {
        override val isTransient = true
        override fun userMessage() = "The server sent an unexpected reply."
    }
}

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val error: ApiError) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(value))
    is ApiResult.Failure -> this
}
