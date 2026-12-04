package com.cse489.smartlandmarks.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cse489.smartlandmarks.domain.Formatters
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.domain.ScoreColors
import com.cse489.smartlandmarks.domain.ScoreRange
import com.cse489.smartlandmarks.ui.components.UNKNOWN_SCORE_ARGB
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import kotlin.math.roundToInt

/** Requirement 2: OpenStreetMap centred on Bangladesh, one score-coloured marker per landmark. */
@Composable
fun MapScreen(viewModel: MapViewModel, scoreRange: ScoreRange, onLandmarkClick: (Int) -> Unit) {
    val landmarks by viewModel.landmarks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnClick by rememberUpdatedState(onLandmarkClick)

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            isTilesScaledToDpi = true
            controller.setZoom(viewModel.cameraZoom)
            controller.setCenter(GeoPoint(viewModel.cameraLat, viewModel.cameraLon))
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.saveCamera(mapView.mapCenter.latitude, mapView.mapCenter.longitude, mapView.zoomLevelDouble)
            mapView.onDetach()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = { map -> map.showLandmarks(landmarks.orEmpty(), scoreRange) { id -> currentOnClick(id) } },
        )
        ScoreLegend(count = landmarks?.count { it.hasLocation } ?: 0, modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
        SmallFloatingActionButton(
            onClick = {
                mapView.controller.animateTo(
                    GeoPoint(MapViewModel.BANGLADESH_LAT, MapViewModel.BANGLADESH_LON),
                    MapViewModel.BANGLADESH_ZOOM,
                    600L,
                )
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) {
            Icon(Icons.Filled.Home, contentDescription = "Centre on Bangladesh")
        }
    }
}

private fun MapView.showLandmarks(landmarks: List<Landmark>, range: ScoreRange, onClick: (Int) -> Unit) {
    overlays.removeAll { it is Marker }
    for (landmark in landmarks) {
        val lat = landmark.lat ?: continue
        val lon = landmark.lon ?: continue
        // Quantised to 5% steps so the icon cache stays small; grey if the server sent no score.
        val color = landmark.score?.let { ScoreColors.argbFor((range.fraction(it) * 20).roundToInt() / 20.0) } ?: UNKNOWN_SCORE_ARGB
        val marker = Marker(this).apply {
            position = GeoPoint(lat, lon)
            title = landmark.title
            snippet = "Score " + (landmark.score?.let { Formatters.score(it) } ?: "—")
            icon = MarkerIcons.drawable(resources, color)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            infoWindow = null // details are shown in our own bottom sheet
            setOnMarkerClickListener { _, _ ->
                onClick(landmark.id)
                true
            }
        }
        overlays.add(marker)
    }
    invalidate()
}

@Composable
private fun ScoreLegend(count: Int, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Score", style = MaterialTheme.typography.labelMedium)
            Box(
                Modifier
                    .width(110.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Brush.horizontalGradient((0..10).map { Color(ScoreColors.argbFor(it / 10.0)) })),
            )
            Row(Modifier.width(110.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Low", style = MaterialTheme.typography.labelSmall)
                Text("High", style = MaterialTheme.typography.labelSmall)
            }
            Text(
                if (count == 1) "1 landmark" else "$count landmarks",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
