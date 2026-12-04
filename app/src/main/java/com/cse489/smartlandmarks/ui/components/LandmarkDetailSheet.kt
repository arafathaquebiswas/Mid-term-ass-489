package com.cse489.smartlandmarks.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.cse489.smartlandmarks.domain.Formatters
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.domain.ScoreRange

/** Details shown when a map marker or list item is tapped; hosts the Visit and Delete actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandmarkDetailSheet(
    landmark: Landmark,
    scoreRange: ScoreRange,
    isVisiting: Boolean,
    onVisit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LandmarkImage(
                url = landmark.imageUrl,
                contentDescription = landmark.title,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(landmark.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                ScoreBadge(landmark.score, scoreRange)
            }
            HorizontalDivider()
            DetailRow("Visits", landmark.visitCount?.toString() ?: "—")
            DetailRow(
                "Average visit distance",
                if (landmark.visitCount == 0) "No visits yet" else Formatters.distance(landmark.avgDistance),
            )
            DetailRow(
                "Location",
                if (landmark.lat != null && landmark.lon != null) {
                    "${Formatters.coordinate(landmark.lat)}, ${Formatters.coordinate(landmark.lon)}"
                } else {
                    "Unknown"
                },
            )
            Button(onClick = onVisit, enabled = !isVisiting, modifier = Modifier.fillMaxWidth()) {
                if (isVisiting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Getting GPS location…")
                } else {
                    Icon(Icons.Filled.LocationOn, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Visit this landmark")
                }
            }
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete landmark")
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
