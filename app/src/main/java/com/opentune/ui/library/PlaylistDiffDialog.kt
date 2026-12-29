package com.opentune.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opentune.data.model.Song
import com.opentune.ui.theme.Text

/**
 * Cross-Platform Playlist Diff Preview dialog (Roadmap F5).
 * Summarizes tracks added/removed before syncing or overwriting a playlist.
 */
@Composable
fun PlaylistDiffDialog(
    playlistName: String,
    localSongs: List<Song>,
    remoteSongs: List<Song>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val localIds = localSongs.map { it.videoId }.toSet()
    val remoteIds = remoteSongs.map { it.videoId }.toSet()
    val added = remoteSongs.count { it.videoId !in localIds }
    val removed = localSongs.count { it.videoId !in remoteIds }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playlist Sync Preview", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(playlistName, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("+$added new tracks from remote", color = MaterialTheme.colorScheme.primary)
                Text("-$removed local-only tracks", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Total after sync: ${remoteSongs.size} tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Apply Sync") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
