package com.cse489.smartlandmarks

import android.content.Context
import com.cse489.smartlandmarks.data.local.AppDatabase
import com.cse489.smartlandmarks.data.remote.LandmarkRemoteDataSource
import com.cse489.smartlandmarks.data.remote.NetworkModule
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.data.repository.VisitRepository
import com.cse489.smartlandmarks.data.settings.SettingsStore
import com.cse489.smartlandmarks.data.sync.SyncScheduler
import com.cse489.smartlandmarks.data.sync.WorkManagerSyncScheduler
import com.cse489.smartlandmarks.data.system.ConnectivityObserver
import com.cse489.smartlandmarks.data.system.LocationProvider
import com.cse489.smartlandmarks.data.system.LocationSource
import com.cse489.smartlandmarks.ui.UiMessenger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Manual dependency injection: one instance of each collaborator for the whole app.
 * The optional parameters exist only so UI tests can substitute fakes; the app uses the defaults.
 */
class AppContainer(
    context: Context,
    /** Always the official server in debug and release builds; only the automated tests pass a MockWebServer URL. */
    val baseUrl: String = BuildConfig.API_BASE_URL,
    defaultApiKey: String = BuildConfig.DEFAULT_API_KEY,
    locationSource: LocationSource? = null,
    onlineState: StateFlow<Boolean>? = null,
) {

    private val appContext = context.applicationContext

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStore(appContext, defaultApiKey)

    val database: AppDatabase = AppDatabase.build(appContext)

    val remote = LandmarkRemoteDataSource(
        NetworkModule.createApi(
            baseUrl = baseUrl,
            client = NetworkModule.createApiClient(settings::currentKey, enableLogging = BuildConfig.DEBUG),
        ),
    )

    val landmarkRepository = LandmarkRepository(remote, database.landmarkDao(), imageBaseUrl = baseUrl)

    private val syncScheduler: SyncScheduler = WorkManagerSyncScheduler(appContext)

    val visitRepository = VisitRepository(database.visitDao(), syncScheduler)

    val isOnline: StateFlow<Boolean> = onlineState ?: ConnectivityObserver(appContext).let { observer ->
        observer.isOnline.stateIn(appScope, SharingStarted.Eagerly, observer.isOnlineNow())
    }

    val locationProvider: LocationSource = locationSource ?: LocationProvider(appContext)

    val messenger = UiMessenger()
}
