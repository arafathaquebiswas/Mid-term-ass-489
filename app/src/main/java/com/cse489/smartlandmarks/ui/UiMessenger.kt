package com.cse489.smartlandmarks.ui

import com.cse489.smartlandmarks.data.remote.ApiError
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

data class SnackbarMessage(
    val text: String,
    val actionLabel: String? = null,
    val long: Boolean = false,
    val onAction: (() -> Unit)? = null,
)

data class DialogMessage(
    val title: String,
    val text: String,
    val confirmLabel: String = "OK",
    val onConfirm: (() -> Unit)? = null,
    val dismissLabel: String? = null,
)

/**
 * App-wide feedback channel (requirement 9): successes and notices go to a Snackbar,
 * errors to a dialog. Any ViewModel can post; the main screen renders them.
 */
class UiMessenger {

    private val snackbarChannel = Channel<SnackbarMessage>(Channel.BUFFERED)
    val snackbars: Flow<SnackbarMessage> = snackbarChannel.receiveAsFlow()

    private val _dialog = MutableStateFlow<DialogMessage?>(null)
    val dialog: StateFlow<DialogMessage?> = _dialog.asStateFlow()

    private val _settingsVisible = MutableStateFlow(false)
    val settingsVisible: StateFlow<Boolean> = _settingsVisible.asStateFlow()

    fun success(text: String, actionLabel: String? = null, long: Boolean = false, onAction: (() -> Unit)? = null) {
        snackbarChannel.trySend(SnackbarMessage(text, actionLabel, long, onAction))
    }

    fun info(text: String) = success(text)

    fun error(
        title: String,
        text: String,
        confirmLabel: String = "OK",
        onConfirm: (() -> Unit)? = null,
        dismissLabel: String? = null,
    ) {
        _dialog.value = DialogMessage(title, text, confirmLabel, onConfirm, dismissLabel)
    }

    /** API failures: an invalid key gets a shortcut to Settings. */
    fun apiError(title: String, error: ApiError) {
        if (error is ApiError.InvalidKey) {
            error("Invalid API key", error.userMessage(), confirmLabel = "Open settings", onConfirm = ::showSettings, dismissLabel = "Close")
        } else {
            error(title, error.userMessage())
        }
    }

    fun dismissDialog() {
        _dialog.value = null
    }

    fun showSettings() {
        _settingsVisible.value = true
    }

    fun hideSettings() {
        _settingsVisible.value = false
    }
}
