package com.cse489.smartlandmarks.domain

/** A landmark as the UI sees it (built from the Room cache, never directly from JSON). */
data class Landmark(
    val id: Int,
    val title: String,
    val lat: Double?,
    val lon: Double?,
    /** Absolute image URL, or null when the server has no image for this landmark. */
    val imageUrl: String?,
    /** Server-computed score; null only if the server omitted it (shown as "—"). */
    val score: Double?,
    val visitCount: Int?,
    val avgDistance: Double?,
    /** Set when the landmark was soft-deleted from this app (shown under "Recently deleted"). */
    val deletedAt: Long? = null,
) {
    val hasLocation: Boolean get() = lat != null && lon != null
}

/** Lifecycle of a visit in the local queue (see ROADMAP.md §0.6). */
enum class VisitStatus {
    /** Saved locally, not yet sent to visit_landmark (e.g. offline). */
    QUEUED,

    /** Accepted by the server; we hold a job_id and poll get_job_status. */
    PENDING,

    /** Job finished; distance is known. */
    DONE,

    /** Permanently failed (rejected request, failed job, unknown job, invalid key...). */
    FAILED,
}

data class Visit(
    val localId: Long,
    val landmarkId: Int,
    val landmarkTitle: String,
    val userLat: Double,
    val userLon: Double,
    val createdAt: Long,
    val status: VisitStatus,
    val jobId: Long?,
    val distance: Double?,
    val error: String?,
    val attempts: Int,
)

/** Resolves the API's relative image path ("uploads/x.jpg") against the server base URL. */
fun resolveImageUrl(baseUrl: String, image: String?): String? {
    val path = image?.trim().orEmpty()
    if (path.isEmpty()) return null
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) return path
    return baseUrl.trimEnd('/') + "/" + path.trimStart('/')
}
