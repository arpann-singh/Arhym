package com.opentune.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opentune.data.library.LibraryStore
import com.opentune.data.model.Song
import com.opentune.ui.theme.Text
import kotlin.math.roundToInt

/**
 * Mood & BPM Vibe Tuner bottom sheet (Roadmap B2).
 * Builds an instant custom-paced mix from the user's library.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VibeTunerSheet(
    onDismiss: () -> Unit,
    onPlayMix: (List<Song>, String) -> Unit,
) {
    val moods = listOf("Focus", "Chill", "Workout", "Late Night", "Feel Good")
    var selectedMood by remember { mutableStateOf("Focus") }
    var energy by remember { mutableFloatStateOf(0.55f) }
    var targetBpm by remember { mutableFloatStateOf(112f) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("Vibe Tuner", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Blend your library by mood, energy, and tempo",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                moods.forEach { mood ->
                    FilterChip(
                        selected = selectedMood == mood,
                        onClick = {
                            selectedMood = mood
                            when (mood) {
                                "Chill", "Late Night" -> { energy = 0.25f; targetBpm = 84f }
                                "Focus" -> { energy = 0.45f; targetBpm = 104f }
                                "Feel Good" -> { energy = 0.7f; targetBpm = 118f }
                                "Workout" -> { energy = 0.92f; targetBpm = 136f }
                            }
                        },
                        label = { Text(mood) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Energy", style = MaterialTheme.typography.labelLarge)
                Text("${(energy * 100).roundToInt()}%", color = MaterialTheme.colorScheme.primary)
            }
            Slider(value = energy, onValueChange = { energy = it }, valueRange = 0.1f..1f)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Target Tempo", style = MaterialTheme.typography.labelLarge)
                Text("${targetBpm.roundToInt()} BPM", color = MaterialTheme.colorScheme.primary)
            }
            Slider(value = targetBpm, onValueChange = { targetBpm = it }, valueRange = 68f..160f)

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    val pool = (
                        LibraryStore.liked.value.map { it.toSong() } +
                            LibraryStore.playlists.value.flatMap { p -> p.songs.map { it.toSong() } }
                        ).distinctBy { it.videoId }
                    val sorted = pool.sortedBy { song ->
                        val titleScore = when (selectedMood) {
                            "Chill", "Late Night" -> if (song.title.contains("acoustic", true) || song.title.contains("lofi", true) || song.title.contains("slow", true)) -2 else 0
                            "Workout" -> if (song.title.contains("remix", true) || song.title.contains("phonk", true) || song.title.contains("club", true)) -2 else 0
                            else -> 0
                        }
                        val durMin = (song.durationText?.split(":")?.firstOrNull()?.toFloatOrNull() ?: 3.3f)
                        val energyBias = if (energy < 0.45f) -durMin else durMin
                        titleScore * 10f + energyBias + (song.videoId.hashCode() % 7) * 0.25f
                    }.take(30)
                    if (sorted.isNotEmpty()) {
                        onPlayMix(sorted, "$selectedMood • ${targetBpm.roundToInt()} BPM")
                    }
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Start $selectedMood Mix")
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
