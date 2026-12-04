package com.cse489.smartlandmarks.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.smartlandmarks.data.repository.LandmarkRepository
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.domain.ScoreRange
import com.cse489.smartlandmarks.domain.SortOrder
import com.cse489.smartlandmarks.domain.applySortAndFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class LandmarkListUiState(
    val loaded: Boolean = false,
    val items: List<Landmark> = emptyList(),
    val totalCount: Int = 0,
    val sortOrder: SortOrder = SortOrder.SCORE_HIGH_TO_LOW,
    /** Active minimum-score filter, or null when every landmark is shown. */
    val minScore: Double? = null,
    /** The distinct real scores, lowest first: the filter slider steps through exactly these. */
    val scoreSteps: List<Double> = emptyList(),
)

class LandmarkListViewModel(repository: LandmarkRepository) : ViewModel() {

    private val sortOrder = MutableStateFlow(SortOrder.SCORE_HIGH_TO_LOW)
    private val minScore = MutableStateFlow<Double?>(null)

    val uiState: StateFlow<LandmarkListUiState> =
        combine(repository.activeLandmarks, sortOrder, minScore) { all, order, chosenMin ->
            // The chosen minimum is kept exactly, even when a refresh removes or changes that score,
            // so the chip, the count and the list always describe the same filter.
            LandmarkListUiState(
                loaded = true,
                items = applySortAndFilter(all, order, chosenMin),
                totalCount = all.size,
                sortOrder = order,
                minScore = chosenMin,
                scoreSteps = scoreSteps(all),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LandmarkListUiState())

    fun setSortOrder(order: SortOrder) {
        sortOrder.value = order
    }

    /** null clears the filter. Only the user changes it: a refresh never does. */
    fun setMinScore(value: Double?) {
        minScore.value = value
    }

    companion object {
        /** Distinct real scores, lowest first (landmarks without a score are not steps). */
        fun scoreSteps(items: List<Landmark>): List<Double> =
            ScoreRange.from(items.mapNotNull { it.score }).steps
    }
}
