package com.cse489.smartlandmarks.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import com.cse489.smartlandmarks.domain.Formatters
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.domain.ScoreRange
import com.cse489.smartlandmarks.domain.SortOrder
import com.cse489.smartlandmarks.ui.components.EmptyState
import com.cse489.smartlandmarks.ui.components.LandmarkImage
import com.cse489.smartlandmarks.ui.components.ScoreBadge

/** Requirement 4: list with title/score/image, sorting by score and a minimum-score filter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandmarkListScreen(
    viewModel: LandmarkListViewModel,
    keyRejected: Boolean,
    scoreRange: ScoreRange,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onLandmarkClick: (Int) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    // A new sort order or filter shows the list from the top (otherwise LazyColumn keeps the
    // previously-first item in view, which after re-sorting can be at the very bottom).
    LaunchedEffect(state.sortOrder, state.minScore) { listState.scrollToItem(0) }
    var filterOpen by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ListControls(
            state = state,
            filterOpen = filterOpen,
            onToggleFilter = { filterOpen = !filterOpen },
            onSortChange = viewModel::setSortOrder,
            onMinScoreChange = viewModel::setMinScore,
        )
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    !state.loaded -> item {
                        Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.totalCount == 0 && keyRejected -> item {
                        EmptyState(
                            Icons.AutoMirrored.Filled.List,
                            "Can't load landmarks",
                            "The server rejected the API key. Check it in Settings.",
                        )
                    }
                    state.totalCount == 0 -> item {
                        EmptyState(Icons.AutoMirrored.Filled.List, "No landmarks yet", "Pull down to refresh.")
                    }
                    state.items.isEmpty() -> item {
                        EmptyState(Icons.AutoMirrored.Filled.List, "Nothing matches", "Lower the minimum score.")
                    }
                }
                items(state.items, key = { it.id }) { landmark ->
                    LandmarkRow(
                        landmark = landmark,
                        scoreRange = scoreRange,
                        onClick = { onLandmarkClick(landmark.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

/** One compact row: sort toggle, filter toggle, count. The slider only appears when asked for. */
@Composable
private fun ListControls(
    state: LandmarkListUiState,
    filterOpen: Boolean,
    onToggleFilter: () -> Unit,
    onSortChange: (SortOrder) -> Unit,
    onMinScoreChange: (Double?) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val highFirst = state.sortOrder == SortOrder.SCORE_HIGH_TO_LOW
            FilterChip(
                selected = true,
                onClick = { onSortChange(if (highFirst) SortOrder.SCORE_LOW_TO_HIGH else SortOrder.SCORE_HIGH_TO_LOW) },
                label = { Text(state.sortOrder.label) },
                leadingIcon = {
                    Icon(
                        if (highFirst) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            FilterChip(
                selected = state.minScore != null || filterOpen,
                onClick = onToggleFilter,
                label = { Text(state.minScore?.let { "Score ≥ ${Formatters.score(it)}" } ?: "Min score") },
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${state.items.size} of ${state.totalCount}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = filterOpen) {
            val steps = state.scoreSteps
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (steps.size < 2) {
                    Text(
                        "All landmarks have the same score.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                } else {
                    // One stop per real score, so outliers cannot make the slider unusable. The thumb sits on the
                    // first score the filter keeps (the last stop if a refresh left no score that high).
                    val position = state.minScore?.let { min ->
                        steps.indexOfFirst { it >= min }.takeIf { it >= 0 } ?: steps.lastIndex
                    } ?: 0
                    Slider(
                        value = position.toFloat(),
                        // The leftmost stop means "no filter", so landmarks without a score are shown too.
                        onValueChange = {
                            val index = it.roundToInt().coerceIn(0, steps.lastIndex)
                            onMinScoreChange(if (index == 0) null else steps[index])
                        },
                        valueRange = 0f..steps.lastIndex.toFloat(),
                        steps = (steps.size - 2).coerceAtLeast(0),
                        modifier = Modifier.weight(1f),
                    )
                }
                // Also shown without a slider, so a filter kept after a refresh can always be removed.
                if (steps.size >= 2 || state.minScore != null) {
                    TextButton(onClick = { onMinScoreChange(null) }, enabled = state.minScore != null) { Text("Clear") }
                }
            }
        }
    }
}

@Composable
private fun LandmarkRow(landmark: Landmark, scoreRange: ScoreRange, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            LandmarkImage(
                url = landmark.imageUrl,
                contentDescription = landmark.title,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(landmark.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    Formatters.visitSummary(landmark.visitCount, landmark.avgDistance),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            ScoreBadge(landmark.score, scoreRange)
        }
    }
}
