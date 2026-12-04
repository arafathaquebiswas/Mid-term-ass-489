package com.cse489.smartlandmarks

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.cse489.smartlandmarks.data.sync.AppWorkerFactory
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import androidx.work.Configuration as WorkConfiguration
import org.osmdroid.config.Configuration as OsmConfiguration

class LandmarksApp : Application(), WorkConfiguration.Provider, ImageLoaderFactory {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        configureOsmdroid()
        // Re-arm the background queue after a restart if visits are still outstanding.
        container.appScope.launch { container.visitRepository.ensureSyncScheduled() }
    }

    /** WorkManager is initialised on demand with a factory that injects the repositories. */
    override val workManagerConfiguration: WorkConfiguration
        get() = WorkConfiguration.Builder()
            .setWorkerFactory(
                AppWorkerFactory(
                    visitDao = { container.database.visitDao() },
                    remote = { container.remote },
                    landmarkRepository = { container.landmarkRepository },
                ),
            )
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.INFO)
            .build()

    /**
     * Images use their own client (no API key interceptor, so the key never goes to image URLs)
     * and a disk cache that ignores server cache headers, so cached images still show offline.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(150L * 1024 * 1024)
                .build()
        }
        .respectCacheHeaders(false)
        .crossfade(true)
        .build()

    /** OpenStreetMap tiles: polite user agent, tile cache in app-private storage (works offline once viewed). */
    private fun configureOsmdroid() {
        val osm = OsmConfiguration.getInstance()
        osm.load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        osm.userAgentValue = "$packageName/${BuildConfig.VERSION_NAME}"
        osm.osmdroidBasePath = File(cacheDir, "osmdroid")
        osm.osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
    }
}
