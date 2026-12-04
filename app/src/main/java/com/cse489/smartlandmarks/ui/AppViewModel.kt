package com.cse489.smartlandmarks.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.smartlandmarks.data.remote.ApiError
import com.cse489.smartlandmarks.data.remote.ApiResult
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.data.repository.VisitRepository
import com.cse489.smartlandmarks.data.settings.SettingsStore
import com.cse489.smartlandmarks.data.system.LocationFix
import com.cse489.smartlandmarks.data.system.LocationSource
import com.cse489.smartlandmarks.domain.Formatters
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.domain.ScoreRange
import com.cse489.smartlandmarks.domain.VisitStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Activity-scoped state shared by all tabs: refresh, selection/details, visits, delete/restore, settings. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(
    private val landmarkRepository: LandmarkRepository,
    private val visitRepository: VisitRepository,
    private val settings: SettingsStore,
    private val locationProvider: LocationSource,
    private val messenger: UiMessenger,
    val isOnline: StateFlow<Boolean>,
) : ViewModel() {

    val apiKey: StateFlow<String> = settings.apiKey

    /** One shared scale so map markers, list badges and the details sheet use the same colours. */
    val scoreRange: StateFlow<ScoreRange> = landmarkRepository.activeLandmarks
        .map { list -> ScoreRange.from(list.mapNotNull { it.score }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ScoreRange.EMPTY)

    val outstandingVisits: StateFlow<Int> =
        visitRepository.outstandingCount.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** True while the server answers 403 invalid_or_expired_key: shown as a persistent banner. */
    private val _keyRejected = MutableStateFlow(false)
    val keyRejected: StateFlow<Boolean> = _keyRejected.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val selectedId = MutableStateFlow<Int?>(null)
    val selectedLandmark: StateFlow<Landmark?> = selectedId
        .flatMapLatest { id -> if (id == null) flowOf(null) else landmarkRepository.observeLandmark(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _visitingLandmarkId = MutableStateFlow<Int?>(null)
    val visitingLandmarkId: StateFlow<Int?> = _visitingLandmarkId.asStateFlow()

    init {
        if (settings.currentKey().isBlank()) messenger.showSettings()
        refresh(userInitiated = false)
        viewModelScope.launch { visitRepository.ensureSyncScheduled() }
        viewModelScope.launch {
            // Back online: refresh the cache; WorkManager drains the visit queue on its own.
            isOnline.drop(1).filter { it }.collect {
                refresh(userInitiated = false)
                visitRepository.ensureSyncScheduled()
            }
        }
        viewModelScope.launch { closeDetailsWhenLandmarkDisappears() }
        viewModelScope.launch { announceVisitOutcomes() }
    }

    fun refresh(userInitiated: Boolean) {
        if (settings.currentKey().isBlank()) {
            if (userInitiated) messenger.showSettings()
            return
        }
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            val result = landmarkRepository.refresh()
            _isRefreshing.value = false
            when (result) {
                is ApiResult.Success -> {
                    _keyRejected.value = false
                    if (userInitiated) messenger.success("Landmarks updated")
                }
                is ApiResult.Failure -> {
                    if (result.error is ApiError.InvalidKey) _keyRejected.value = true
                    reportRefreshFailure(result.error, userInitiated)
                }
            }
        }
    }

    private fun reportRefreshFailure(error: ApiError, userInitiated: Boolean) {
        when {
            error is ApiError.InvalidKey -> messenger.apiError("Couldn't load landmarks", error)
            error is ApiError.Network && !userInitiated -> messenger.info("Offline — showing saved landmarks")
            error is ApiError.Network -> messenger.error(
                "You're offline",
                "Showing saved landmarks. They update by themselves when you're back online.",
            )
            else -> messenger.error("Couldn't load landmarks", error.userMessage())
        }
    }

    fun select(landmarkId: Int) {
        selectedId.value = landmarkId
    }

    fun clearSelection() {
        selectedId.value = null
    }

    /** Requirement 3: GPS fix → queue visit → WorkManager sends it and polls the job. */
    fun visit(landmark: Landmark) {
        if (_visitingLandmarkId.value != null) return
        if (settings.currentKey().isBlank()) {
            messenger.showSettings()
            return
        }
        _visitingLandmarkId.value = landmark.id
        viewModelScope.launch {
            try {
                when (val fix = locationProvider.currentLocation()) {
                    is LocationFix.Success -> {
                        visitRepository.queueVisit(landmark.id, landmark.title, fix.lat, fix.lon)
                        // Close the details sheet: it is its own window and would hide the Snackbar.
                        if (selectedId.value == landmark.id) selectedId.value = null
                        if (isOnline.value) {
                            messenger.info("Visit sent — measuring distance…")
                        } else {
                            messenger.info("You're offline. Visit saved — it will be sent automatically.")
                        }
                    }
                    LocationFix.PermissionDenied -> messenger.error(
                        "Location permission needed",
                        "Allow location access to visit landmarks.",
                    )
                    LocationFix.LocationDisabled -> messenger.error(
                        "Location is turned off",
                        "Turn on location and try again.",
                    )
                    LocationFix.Unavailable -> messenger.error(
                        "Couldn't get your location",
                        "No GPS signal right now. Please try again.",
                    )
                }
            } finally {
                _visitingLandmarkId.value = null
            }
        }
    }

    fun retryVisit(localId: Long) {
        viewModelScope.launch {
            if (visitRepository.retry(localId)) messenger.info("Visit queued again")
        }
    }

    fun delete(landmark: Landmark) {
        viewModelScope.launch {
            when (val result = landmarkRepository.delete(landmark.id)) {
                is ApiResult.Success -> {
                    if (selectedId.value == landmark.id) selectedId.value = null
                    messenger.success("Deleted “${landmark.title}”", actionLabel = "Undo", long = true) { restore(landmark) }
                }
                is ApiResult.Failure -> messenger.apiError("Couldn't delete landmark", result.error)
            }
        }
    }

    fun restore(landmark: Landmark) {
        viewModelScope.launch {
            when (val result = landmarkRepository.restore(landmark.id)) {
                is ApiResult.Success -> messenger.success("Restored “${landmark.title}”")
                is ApiResult.Failure -> messenger.apiError("Couldn't restore landmark", result.error)
            }
        }
    }

    fun saveApiKey(key: String) {
        val changed = key.trim() != settings.currentKey()
        settings.setApiKey(key)
        messenger.hideSettings()
        if (changed) {
            viewModelScope.launch {
                // Scores differ per key, so cached data from another key must not be shown.
                landmarkRepository.clearCache()
                refresh(userInitiated = true)
            }
        }
    }

    private suspend fun closeDetailsWhenLandmarkDisappears() {
        selectedId
            .flatMapLatest { id -> if (id == null) emptyFlow() else landmarkRepository.observeLandmark(id).map { id to it } }
            .collect { (id, landmark) ->
                if (landmark == null && selectedId.value == id) {
                    selectedId.value = null
                    messenger.info("That landmark is no longer available")
                }
            }
    }

    /** Tells the user when a background job finishes, whichever tab they are on. */
    private suspend fun announceVisitOutcomes() {
        var known: Map<Long, VisitStatus>? = null
        visitRepository.history.collect { visits ->
            val previous = known
            if (previous != null) {
                for (visit in visits) {
                    val before = previous[visit.localId] ?: continue
                    if (before == visit.status) continue
                    when (visit.status) {
                        VisitStatus.DONE -> messenger.success(
                            "Visit recorded · ${Formatters.distance(visit.distance)} from ${visit.landmarkTitle}",
                            long = true,
                        )
                        VisitStatus.FAILED -> messenger.error(
                            "Visit failed",
                            "${visit.landmarkTitle}: ${visit.error ?: "unknown error"}",
                            confirmLabel = "Retry",
                            onConfirm = { retryVisit(visit.localId) },
                            dismissLabel = "Close",
                        )
                        else -> Unit
                    }
                }
            }
            known = visits.associate { it.localId to it.status }
        }
    }
}
