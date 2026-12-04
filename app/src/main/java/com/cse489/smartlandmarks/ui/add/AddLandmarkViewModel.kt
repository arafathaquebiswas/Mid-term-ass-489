package com.cse489.smartlandmarks.ui.add

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.smartlandmarks.data.remote.ApiResult
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.data.system.ImageCompressor
import com.cse489.smartlandmarks.data.system.LocationFix
import com.cse489.smartlandmarks.data.system.LocationSource
import com.cse489.smartlandmarks.domain.Formatters
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.ui.UiMessenger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

data class AddLandmarkUiState(
    val title: String = "",
    val lat: String = "",
    val lon: String = "",
    val imageFile: File? = null,
    val processingImage: Boolean = false,
    val locating: Boolean = false,
    val submitting: Boolean = false,
    val errors: FormErrors = FormErrors(),
    val autoLocateAttempted: Boolean = false,
)

/** Requirement 6: title + lat/lon (auto-filled from GPS) + image, uploaded as multipart/form-data. */
class AddLandmarkViewModel(
    private val appContext: Context,
    private val repository: LandmarkRepository,
    private val locationProvider: LocationSource,
    private val messenger: UiMessenger,
    private val isOnline: StateFlow<Boolean>,
    private val hasApiKey: () -> Boolean,
) : ViewModel() {

    private val _state = MutableStateFlow(AddLandmarkUiState())
    val state: StateFlow<AddLandmarkUiState> = _state.asStateFlow()

    /** "View" part of the tab: landmarks deleted from this app, restorable. */
    val deleted: StateFlow<List<Landmark>> =
        repository.deletedLandmarks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun hasLocationPermission() = locationProvider.hasPermission()

    fun onTitleChange(value: String) = _state.update { it.copy(title = value, errors = it.errors.copy(title = null)) }

    fun onLatChange(value: String) = _state.update { it.copy(lat = value, errors = it.errors.copy(lat = null)) }

    fun onLonChange(value: String) = _state.update { it.copy(lon = value, errors = it.errors.copy(lon = null)) }

    fun markAutoLocateAttempted() = _state.update { it.copy(autoLocateAttempted = true) }

    /**
     * @param automatic true when triggered on opening the tab: never overwrites coordinates the
     * user already typed and reports problems quietly.
     */
    fun fillCurrentLocation(automatic: Boolean) {
        val current = _state.value
        if (current.locating) return
        if (automatic && (current.lat.isNotBlank() || current.lon.isNotBlank())) return
        _state.update { it.copy(locating = true) }
        viewModelScope.launch {
            val fix = locationProvider.currentLocation()
            _state.update { it.copy(locating = false) }
            when (fix) {
                is LocationFix.Success -> {
                    _state.update {
                        it.copy(
                            lat = Formatters.coordinate(fix.lat),
                            lon = Formatters.coordinate(fix.lon),
                            errors = it.errors.copy(lat = null, lon = null),
                        )
                    }
                    if (!automatic) messenger.info("Location updated")
                }
                LocationFix.PermissionDenied -> onLocationPermissionDenied(automatic)
                LocationFix.LocationDisabled ->
                    if (!automatic) messenger.error("Location is turned off", "Turn on location, or type the coordinates.")
                LocationFix.Unavailable ->
                    if (!automatic) messenger.error("Couldn't get your location", "No GPS signal right now. Try again, or type the coordinates.")
            }
        }
    }

    fun onLocationPermissionDenied(automatic: Boolean) {
        if (!automatic) {
            messenger.error("Location permission needed", "Allow location access, or type the coordinates.")
        }
    }

    fun onImageSelected(uri: Uri) {
        _state.update { it.copy(processingImage = true) }
        viewModelScope.launch {
            try {
                val file = ImageCompressor.prepareForUpload(appContext, uri)
                val previous = _state.value.imageFile
                _state.update { it.copy(imageFile = file, errors = it.errors.copy(image = null)) }
                previous?.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messenger.error("Couldn't use that photo", "Please choose a different photo.")
            } finally {
                _state.update { it.copy(processingImage = false) }
            }
        }
    }

    fun submit() {
        val current = _state.value
        if (current.submitting || current.processingImage) return
        val (input, errors) = LandmarkFormValidator.validate(current.title, current.lat, current.lon, current.imageFile != null)
        _state.update { it.copy(errors = errors) }
        if (input == null) {
            messenger.info("Please fix the highlighted fields")
            return
        }
        if (!hasApiKey()) {
            messenger.showSettings()
            return
        }
        if (!isOnline.value) {
            messenger.error("You're offline", "Adding a landmark needs internet. Please try again when you're online.")
            return
        }
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            when (val result = repository.create(input.title, input.lat, input.lon, current.imageFile)) {
                is ApiResult.Success -> {
                    current.imageFile?.delete()
                    _state.value = AddLandmarkUiState(autoLocateAttempted = true)
                    messenger.success("“${input.title}” added")
                }
                is ApiResult.Failure -> {
                    _state.update { it.copy(submitting = false) }
                    messenger.apiError("Couldn't create landmark", result.error)
                }
            }
        }
    }
}
