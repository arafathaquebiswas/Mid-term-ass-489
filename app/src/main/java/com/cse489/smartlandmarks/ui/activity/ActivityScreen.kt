package com.cse489.smartlandmarks.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cse489.smartlandmarks.domain.Formatters
import com.cse489.smartlandmarks.domain.Visit
import com.cse489.smartlandmarks.domain.VisitStatus
import com.cse489.smartlandmarks.ui.components.EmptyState

/** Requirement 5: recent visits with landmark name, visit time and distance. */
@Composable
fun ActivityScreen(viewModel: ActivityViewModel) {
    val visits by viewModel.visits.collectAsStateWithLifecycle()
    val list = visits
    when {
        list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        list.isEmpty() -> EmptyState(
            Icons.Filled.DateRange,
            "No visits yet",
            "Open a landmark and tap “Visit this landmark”.",
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent visits (${list.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (list.any { it.status == VisitStatus.DONE || it.status == VisitStatus.FAILED }) {
                        TextButton(onClick = viewModel::clearFinished) { Text("Clear finished") }
                    }
                }
            }
            items(list, key = { it.localId }) { visit ->
                VisitRow(visit, onRetry = { viewModel.retry(visit.localId) }, modifier = Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun VisitRow(visit: Visit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(visit.landmarkTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                StatusChip(visit.status)
            }
            Text(
                "Visited ${Formatters.dateTime(visit.createdAt)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (visit.status) {
                VisitStatus.DONE -> Text(
                    "Distance: ${Formatters.distance(visit.distance)}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                VisitStatus.PENDING -> Text("Measuring distance…", style = MaterialTheme.typography.bodyMedium)
                VisitStatus.QUEUED -> Text("Waiting to send…", style = MaterialTheme.typography.bodyMedium)
                VisitStatus.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        visit.error ?: "The visit failed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: VisitStatus) {
    val (label, background) = when (status) {
        VisitStatus.QUEUED -> "Queued" to Color(0xFF8D6E00)
        VisitStatus.PENDING -> "Processing" to Color(0xFF1565C0)
        VisitStatus.DONE -> "Done" to Color(0xFF2E7D32)
        VisitStatus.FAILED -> "Failed" to Color(0xFFC62828)
    }
    Surface(color = background, contentColor = Color.White, shape = RoundedCornerShape(50)) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}
