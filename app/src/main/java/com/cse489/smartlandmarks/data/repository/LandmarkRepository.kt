package com.cse489.smartlandmarks.data.repository

import com.cse489.smartlandmarks.data.local.LandmarkDao
import com.cse489.smartlandmarks.data.local.toDomain
import com.cse489.smartlandmarks.data.local.toEntity
import com.cse489.smartlandmarks.data.remote.ApiError
import com.cse489.smartlandmarks.data.remote.ApiResult
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.remote.map
import com.cse489.smartlandmarks.domain.Landmark
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Room is the single source of truth: the UI observes [activeLandmarks]; network results are
 * written into Room. When the network fails the cached rows stay visible (offline support).
 */
class LandmarkRepository(
    private val remote: LandmarkRemoteDataSource,
    private val dao: LandmarkDao,
    private val imageBaseUrl: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    val activeLandmarks: Flow<List<Landmark>> =
        dao.observeActive().map { rows -> rows.map { it.toDomain(imageBaseUrl) } }

    val deletedLandmarks: Flow<List<Landmark>> =
        dao.observeDeleted().map { rows -> rows.map { it.toDomain(imageBaseUrl) } }

    /** Emits null when the landmark disappears or is soft-deleted, so open screens can close safely. */
    fun observeLandmark(id: Int): Flow<Landmark?> =
        dao.observeById(id).map { row -> row?.takeIf { it.isActive }?.toDomain(imageBaseUrl) }

    /** Fetches get_landmarks and mirrors it into the cache. Returns the number of active landmarks. */
    suspend fun refresh(): ApiResult<Int> = when (val result = remote.fetchLandmarks()) {
        is ApiResult.Success -> {
            val now = clock()
            // get_landmarks only returns active rows; filter defensively in case is_active = 0 sneaks in.
            val active = result.value.filter { it.isActive }.map { it.toEntity(now) }
            dao.replaceActive(active)
            ApiResult.Success(active.size)
        }
        is ApiResult.Failure -> result
    }

    suspend fun create(title: String, lat: Double, lon: Double, image: File?): ApiResult<Int?> {
        val result = remote.createLandmark(title, lat, lon, image)
        if (result is ApiResult.Success) refresh()
        return result.map { it.id }
    }

    suspend fun delete(id: Int): ApiResult<Unit> {
        val result = remote.deleteLandmark(id)
        when {
            result is ApiResult.Success -> dao.markDeleted(id, clock())
            // Already gone on the server: resync so the list stops showing it.
            result is ApiResult.Failure && result.error is ApiError.NotFound -> refresh()
        }
        return result
    }

    suspend fun restore(id: Int): ApiResult<Unit> {
        val result = remote.restoreLandmark(id)
        if (result is ApiResult.Success) {
            dao.markRestored(id)
            refresh()
        }
        return result
    }

    suspend fun clearCache() = dao.clear()
}
