package io.github.viyh.freedrift.ui

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.viyh.freedrift.audio.PlaybackLog
import kotlinx.coroutines.launch

/** Settings entry for the on-device playback log: what paused or stopped playback, and when. */
@Composable
fun PlaybackLogCard() {
    var open by remember { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Playback log",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    "What paused or stopped playback, and when. Handy if it goes quiet overnight. Stays on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { open = true }) { Text("View") }
        }
    }

    if (open) {
        PlaybackLogDialog(onDismiss = { open = false })
    }
}

@Composable
private fun PlaybackLogDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(PlaybackLog.entries(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback log") },
        text = {
            if (entries.isEmpty()) {
                Text(
                    "Nothing logged yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(entries) { entry ->
                        Column {
                            Text(
                                PlaybackLog.formatTime(entry.at),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        val text = PlaybackLog.export(entries)
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Playback log", text))) }
                    },
                    enabled = entries.isNotEmpty(),
                ) { Text("Copy") }
                TextButton(
                    onClick = {
                        PlaybackLog.clear(context)
                        entries = emptyList()
                    },
                    enabled = entries.isNotEmpty(),
                ) { Text("Clear") }
            }
        },
    )
}
