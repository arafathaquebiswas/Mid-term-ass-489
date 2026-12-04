package com.cse489.smartlandmarks.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Offline / background-sync status strip shown under the top bar. */
@Composable
fun ConnectionBanner(isOnline: Boolean, outstandingVisits: Int) {
    AnimatedVisibility(visible = !isOnline || outstandingVisits > 0) {
        val colors = MaterialTheme.colorScheme
        Surface(
            color = if (isOnline) colors.secondaryContainer else colors.errorContainer,
            contentColor = if (isOnline) colors.onSecondaryContainer else colors.onErrorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isOnline) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                val visits = if (outstandingVisits == 1) "1 visit" else "$outstandingVisits visits"
                Text(
                    text = when {
                        !isOnline && outstandingVisits > 0 -> "You're offline · $visits waiting to send"
                        !isOnline -> "You're offline · showing saved data"
                        else -> "Sending $visits…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Shown on every tab while the official server rejects the key — the app never substitutes other data. */
@Composable
fun KeyRejectedBanner(onChangeKey: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.errorContainer, contentColor = colors.onErrorContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                "The server rejected the API key (invalid_or_expired_key).",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onChangeKey) { Text("Change key") }
        }
    }
}
