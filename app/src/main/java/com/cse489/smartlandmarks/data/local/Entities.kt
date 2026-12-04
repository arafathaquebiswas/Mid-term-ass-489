package com.cse489.smartlandmarks.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.cse489.smartlandmarks.data.remote.RemoteLandmark
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.domain.Visit
import com.cse489.smartlandmarks.domain.VisitStatus
import com.cse489.smartlandmarks.domain.resolveImageUrl

/** Cached copy of a landmark. Rows soft-deleted from this app stay (isActive = 0) so they can be restored. */
@Entity(tableName = "landmarks")
data class LandmarkEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val lat: Double?,
    val lon: Double?,
    val image: String?,
    val score: Double?,
    val visitCount: Int?,
    val avgDistance: Double?,
    val isActive: Boolean = true,
    val deletedAt: Long? = null,
    val fetchedAt: Long,
)

/** One visit request. Doubles as the offline queue and the visit history. */
@Entity(tableName = "visits", indices = [Index("status"), Index("createdAt")])
data class VisitEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val landmarkId: Int,
    /** Snapshot so the history still reads correctly if the landmark is later deleted or renamed. */
    val landmarkTitle: String,
    val userLat: Double,
    val userLon: Double,
    val createdAt: Long,
    val status: VisitStatus,
    val jobId: Long? = null,
    val distance: Double? = null,
    val error: String? = null,
    val attempts: Int = 0,
    val updatedAt: Long = createdAt,
)

fun RemoteLandmark.toEntity(fetchedAt: Long) = LandmarkEntity(
    id = id,
    title = title,
    lat = lat,
    lon = lon,
    image = image,
    score = score,
    visitCount = visitCount,
    avgDistance = avgDistance,
    isActive = isActive,
    deletedAt = null,
    fetchedAt = fetchedAt,
)

fun LandmarkEntity.toDomain(imageBaseUrl: String) = Landmark(
    id = id,
    title = title,
    lat = lat,
    lon = lon,
    imageUrl = resolveImageUrl(imageBaseUrl, image),
    score = score,
    visitCount = visitCount,
    avgDistance = avgDistance,
    deletedAt = deletedAt,
)

fun VisitEntity.toDomain() = Visit(
    localId = localId,
    landmarkId = landmarkId,
    landmarkTitle = landmarkTitle,
    userLat = userLat,
    userLon = userLon,
    createdAt = createdAt,
    status = status,
    jobId = jobId,
    distance = distance,
    error = error,
    attempts = attempts,
)
