package com.opentune.ui.theme

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.opentune.data.settings.AppSettings
import androidx.compose.runtime.collectAsState

/**
 * A3: Observes Android PowerManager power-save mode so heavy GPU animations
 * (spinning vinyl/discs, ambient glow) throttle automatically when Battery Saver is active.
 */
@Composable
fun rememberBatteryThrottle(): Boolean {
    val ui by AppSettings.ui.collectAsState()
    if (!ui.adaptiveBatteryThrottle) return false
    val context = LocalContext.current
    val pm = remember(context) { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    var saving by remember { mutableStateOf(pm?.isPowerSaveMode == true) }
    DisposableEffect(pm) {
        if (pm == null) return@DisposableEffect onDispose {}
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, i: android.content.Intent?) {
                saving = pm.isPowerSaveMode
            }
        }
        val filter = android.content.IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        context.registerReceiver(receiver, filter)
        saving = pm.isPowerSaveMode
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return saving
}
