package com.cse489.smartlandmarks.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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
import com.cse489.smartlandmarks.domain.SortOrder
import com.cse489.smartlandmarks.domain.applySortAndFilter
import com.cse489.smartlandmarks.ui.components.ScoreBadge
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
    // Landmarks at exactly the same coordinates hide each other's pins; a tap there lists all of them.
    var sameSpotIds by remember { mutableStateOf<List<Int>?>(null) }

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
            update = { map ->
                map.showLandmarks(
                    landmarks.orEmpty(),
                    scoreRange,
                    onClick = { id -> currentOnClick(id) },
                    onSameSpotClick = { ids -> sameSpotIds = ids },
                )
            },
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

    sameSpotIds?.let { ids ->
        // Read from the latest data, highest score first, like the list.
        val here = applySortAndFilter(landmarks.orEmpty().filter { it.id in ids }, SortOrder.SCORE_HIGH_TO_LOW, null)
        if (here.isNotEmpty()) {
            SameSpotDialog(
                landmarks = here,
                scoreRange = scoreRange,
                onPick = { id ->
                    sameSpotIds = null
                    currentOnClick(id)
                },
                onDismiss = { sameSpotIds = null },
            )
        }
    }
}

/** Several landmarks share one spot: the user picks which one to open. */
@Composable
private fun SameSpotDialog(landmarks: List<Landmark>, scoreRange: ScoreRange, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (landmarks.size == 1) "1 landmark here" else "${landmarks.size} landmarks here") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "They are at the same spot. Pick one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                landmarks.forEach { landmark ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(landmark.id) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(landmark.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        ScoreBadge(landmark.score, scoreRange)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun MapView.showLandmarks(
    landmarks: List<Landmark>,
    range: ScoreRange,
    onClick: (Int) -> Unit,
    onSameSpotClick: (List<Int>) -> Unit,
) {
    overlays.removeAll { it is Marker }
    // Coordinates are never changed: every landmark keeps its own marker at its real position.
    val idsAtSpot = landmarks.filter { it.hasLocation }.groupBy({ it.lat to it.lon }, { it.id })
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
                val sameSpot = idsAtSpot[lat to lon].orEmpty()
                if (sameSpot.size > 1) onSameSpotClick(sameSpot) else onClick(landmark.id)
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
