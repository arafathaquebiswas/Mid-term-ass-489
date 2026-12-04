package com.cse489.smartlandmarks.ui.add

import android.Manifest
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.ui.UiMessenger
import com.cse489.smartlandmarks.ui.components.LandmarkImage
import java.io.File

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/** The "Add/View" tab: add a landmark (requirement 6) and view/restore deleted ones (requirement 7). */
@Composable
fun AddViewScreen(
    viewModel: AddLandmarkViewModel,
    messenger: UiMessenger,
    viewerUrl: String,
    onRestore: (Landmark) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    var autoLocateRequest by rememberSaveable { mutableStateOf(false) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val automatic = autoLocateRequest
        autoLocateRequest = false
        if (grants.values.any { it }) viewModel.fillCurrentLocation(automatic) else viewModel.onLocationPermissionDenied(automatic)
    }

    // Auto-fetch the GPS position for a new entry when the tab is first opened.
    LaunchedEffect(Unit) {
        if (!state.autoLocateAttempted) {
            viewModel.markAutoLocateAttempted()
            if (viewModel.hasLocationPermission()) {
                viewModel.fillCurrentLocation(automatic = true)
            } else {
                autoLocateRequest = true
                locationPermission.launch(LOCATION_PERMISSIONS)
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::onImageSelected)
    }
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingCapture?.toUri()
        pendingCapture = null
        if (saved && uri != null) viewModel.onImageSelected(uri)
    }
    fun launchCamera() {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCapture = uri.toString()
        try {
            takePicture.launch(uri)
        } catch (e: ActivityNotFoundException) {
            pendingCapture = null
            messenger.error("No camera app", "This device has no camera app. Choose a photo from the gallery instead.")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding() // keep the form scrollable above the keyboard
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("New landmark", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.title,
                    onValueChange = viewModel::onTitleChange,
                    label = { Text("Title") },
                    isError = state.errors.title != null,
                    supportingText = state.errors.title?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CoordinateField("Latitude", state.lat, state.errors.lat, viewModel::onLatChange, Modifier.weight(1f))
                    CoordinateField("Longitude", state.lon, state.errors.lon, viewModel::onLonChange, Modifier.weight(1f))
                }
                TextButton(
                    onClick = {
                        if (viewModel.hasLocationPermission()) {
                            viewModel.fillCurrentLocation(automatic = false)
                        } else {
                            autoLocateRequest = false
                            locationPermission.launch(LOCATION_PERMISSIONS)
                        }
                    },
                    enabled = !state.locating,
                ) {
                    if (state.locating) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.locating) "Finding your location…" else "Use my location")
                }

                ImagePreview(state.imageFile, state.processingImage, state.errors.image)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !state.processingImage,
                        modifier = Modifier.weight(1f),
                    ) { Text("Gallery") }
                    OutlinedButton(
                        onClick = ::launchCamera,
                        enabled = !state.processingImage,
                        modifier = Modifier.weight(1f),
                    ) { Text("Camera") }
                }

                Button(
                    onClick = viewModel::submit,
                    enabled = !state.submitting && !state.processingImage,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.submitting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Adding…")
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add landmark")
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recently deleted (${deleted.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { runCatching { uriHandler.openUri(viewerUrl) } }) { Text("Web map") }
                }
                if (deleted.isEmpty()) {
                    Text(
                        "Deleted landmarks show up here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                deleted.forEachIndexed { index, landmark ->
                    if (index > 0) HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LandmarkImage(landmark.imageUrl, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.width(12.dp))
                        Text(landmark.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onRestore(landmark) }) { Text("Restore") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoordinateField(label: String, value: String, error: String?, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

@Composable
private fun ImagePreview(file: File?, processing: Boolean, error: String?) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().height(150.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                processing -> CircularProgressIndicator()
                file != null -> AsyncImage(
                    model = file,
                    contentDescription = "Selected image",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Text(
                    error ?: "No photo yet",
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
