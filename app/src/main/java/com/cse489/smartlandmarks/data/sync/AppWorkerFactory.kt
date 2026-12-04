package com.cse489.smartlandmarks.data.sync

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.cse489.smartlandmarks.data.local.VisitDao
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.repository.LandmarkRepository

/** Injects dependencies into workers (WorkManager otherwise only passes Context + params). */
class AppWorkerFactory(
    private val visitDao: () -> VisitDao,
    private val remote: () -> LandmarkRemoteDataSource,
    private val landmarkRepository: () -> LandmarkRepository,
) : WorkerFactory() {

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        VisitSyncWorker::class.java.name ->
            VisitSyncWorker(appContext, workerParameters, visitDao(), remote(), landmarkRepository())
        else -> null
    }
}
