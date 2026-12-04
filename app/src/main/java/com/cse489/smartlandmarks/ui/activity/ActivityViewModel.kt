package com.cse489.smartlandmarks.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cse489.smartlandmarks.data.repository.VisitRepository
import com.cse489.smartlandmarks.domain.Visit
import com.cse489.smartlandmarks.ui.UiMessenger
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ActivityViewModel(
    private val visitRepository: VisitRepository,
    private val messenger: UiMessenger,
) : ViewModel() {

    /** null while loading. */
    val visits: StateFlow<List<Visit>?> =
        visitRepository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun retry(localId: Long) {
        viewModelScope.launch {
            if (visitRepository.retry(localId)) messenger.info("Visit queued again — it will be sent when online")
        }
    }

    fun clearFinished() {
        viewModelScope.launch {
            visitRepository.clearFinished()
            messenger.info("Finished visits cleared")
        }
    }
}
