package com.cse489.smartlandmarks.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.domain.Landmark
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class MapViewModel(repository: LandmarkRepository) : ViewModel() {

    val landmarks: StateFlow<List<Landmark>?> =
        repository.activeLandmarks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Camera survives tab switches (the MapView itself is recreated). */
    var cameraLat = BANGLADESH_LAT
        private set
    var cameraLon = BANGLADESH_LON
        private set
    var cameraZoom = BANGLADESH_ZOOM
        private set

    fun saveCamera(lat: Double, lon: Double, zoom: Double) {
        cameraLat = lat
        cameraLon = lon
        cameraZoom = zoom
    }

    companion object {
        /** Geographic centre of Bangladesh; zoom 7 shows the whole country on a phone. */
        const val BANGLADESH_LAT = 23.685
        const val BANGLADESH_LON = 90.3563
        const val BANGLADESH_ZOOM = 7.0
    }
}
