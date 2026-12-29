package com.opentune.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opentune.data.settings.AppSettings
import com.opentune.ui.theme.Text
import kotlinx.coroutines.delay

/**
 * Global Focus Pomodoro Music Timer state + modal controller (Roadmap E6).
 */
object PomodoroController {
    var running by mutableStateOf(false)
    var inBreak by mutableStateOf(false)
    var secondsLeft by mutableIntStateOf(25 * 60)

    fun start(focusMin: Int = AppSettings.ui.value.pomodoroFocusMinutes) {
        inBreak = false
        secondsLeft = focusMin.coerceIn(5, 90) * 60
        running = true
    }

    fun stop() {
        running = false
    }
}

@Composable
fun PomodoroTicker(onPhaseComplete: (enteredBreak: Boolean) -> Unit) {
    LaunchedEffect(PomodoroController.running) {
        while (PomodoroController.running) {
            delay(1000L)
            if (PomodoroController.secondsLeft > 0) {
                PomodoroController.secondsLeft -= 1
            } else {
                val nextBreak = !PomodoroController.inBreak
                PomodoroController.inBreak = nextBreak
                val mins = if (nextBreak) AppSettings.ui.value.pomodoroBreakMinutes else AppSettings.ui.value.pomodoroFocusMinutes
                PomodoroController.secondsLeft = mins.coerceIn(1, 60) * 60
                onPhaseComplete(nextBreak)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroSheet(
    onDismiss: () -> Unit,
    onStartFocusMusic: () -> Unit,
) {
    val ui = AppSettings.ui.value
    val mins = PomodoroController.secondsLeft / 60
    val secs = PomodoroController.secondsLeft % 60
    val formatted = "%02d:%02d".format(mins, secs)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (PomodoroController.inBreak) "Break Time" else "Focus Pomodoro",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                formatted,
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 25, 45, 60).forEach { m ->
                    FilterChip(
                        selected = ui.pomodoroFocusMinutes == m,
                        onClick = {
                            AppSettings.updateUi { it.copy(pomodoroFocusMinutes = m) }
                            if (!PomodoroController.running) PomodoroController.secondsLeft = m * 60
                        },
                        label = { Text("${m}m") },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (PomodoroController.running) {
                    OutlinedButton(onClick = { PomodoroController.stop() }, modifier = Modifier.weight(1f)) {
                        Text("Stop")
                    }
                } else {
                    Button(
                        onClick = {
                            PomodoroController.start(ui.pomodoroFocusMinutes)
                            onStartFocusMusic()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Start Focus")
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
