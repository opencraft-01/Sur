package com.primebox.compose

import android.app.Activity
import android.os.Build
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.primebox.data.Store

/**
 * "Ultra high refresh rate": asks the display for its fastest mode (120 Hz where the panel has it, otherwise
 * whatever its maximum is) for the whole app. Android would otherwise drop many apps to 60 Hz.
 * Off hands control back to the system's adaptive rate.
 */
object RefreshPrefs {
    var enabled by mutableStateOf(Store.ultraRefresh)
        private set

    fun set(activity: Activity?, value: Boolean) {
        Store.ultraRefresh = value
        enabled = value
        activity?.let { apply(it) }
    }

    /** Safe to call often (onCreate, onResume, after a display change); it only touches window attributes. */
    fun apply(activity: Activity) {
        val window = activity.window ?: return
        runCatching { if (enabled) requestMax(activity, window) else release(window) }
    }

    @Suppress("DEPRECATION")
    private fun display(activity: Activity) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display else activity.windowManager.defaultDisplay

    private fun requestMax(activity: Activity, window: Window) {
        val display = display(activity) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val current = display.mode
        // same resolution as now, so the screen never flickers through a mode switch; the fastest of those
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: current
        val lp = window.attributes
        lp.preferredDisplayModeId = best.modeId
        lp.preferredRefreshRate = best.refreshRate
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+: also lift the lower bound so the system never idles the window below the top rate
            runCatching {
                lp.javaClass.getField("preferredMinDisplayRefreshRate").setFloat(lp, best.refreshRate)
                lp.javaClass.getField("preferredMaxDisplayRefreshRate").setFloat(lp, best.refreshRate)
            }
        }
        window.attributes = lp
    }

    private fun release(window: Window) {
        val lp = window.attributes
        lp.preferredDisplayModeId = 0
        lp.preferredRefreshRate = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                lp.javaClass.getField("preferredMinDisplayRefreshRate").setFloat(lp, 0f)
                lp.javaClass.getField("preferredMaxDisplayRefreshRate").setFloat(lp, 0f)
            }
        }
        window.attributes = lp
    }
}

/**
 * Android itself caps every app to 60 Hz while Battery Saver is on; no app can lift that. So when the user wants
 * ultra refresh and Battery Saver is on, say so once per launch and offer the one-tap way to the setting.
 */
@androidx.compose.runtime.Composable
fun RefreshPowerNotice() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var saving by androidx.compose.runtime.remember { mutableStateOf(false) }
    var dismissed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(context) {
        val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        saving = pm.isPowerSaveMode
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, i: android.content.Intent?) {
                saving = pm.isPowerSaveMode
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, receiver,
            android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    // not while the splash logo is still flying: the dialog would cover it
    val flight = LocalLogoFlight.current
    val splashDone = flight == null || flight.done
    if (RefreshPrefs.enabled && saving && !dismissed && splashDone) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dismissed = true },
            title = { androidx.compose.material3.Text("Battery Saver is limiting the screen") },
            text = {
                androidx.compose.material3.Text(
                    "While Battery Saver is on, Android forces every app down to 60 Hz. Turn it off to get 120 Hz in PrimeBox."
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    dismissed = true
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { androidx.compose.material3.Text("Open settings") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { dismissed = true }) {
                    androidx.compose.material3.Text("Not now")
                }
            }
        )
    }
}
