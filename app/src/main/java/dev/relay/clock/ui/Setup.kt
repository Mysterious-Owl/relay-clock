package dev.relay.clock.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.relay.clock.R
import dev.relay.clock.widget.*

private data class Problem(val text: String, val button: String, val fix: () -> Unit)

/** Shows only what would stop an alarm from ringing properly, and disappears once fixed. */
@SuppressLint("BatteryLife")
@Composable
fun SetupCard() {
    val ctx = LocalContext.current
    var check by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { check++ }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        check++
        if (!granted) ctx.open(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    }
    val problem = remember(check) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val pkg = Uri.parse("package:${ctx.packageName}")
        when {
            !nm.areNotificationsEnabled() -> Problem("Allow notifications so alarms can show on the lock screen.", "Allow") {
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent() -> Problem("Allow full-screen alarms so the ringing screen can open.", "Allow") {
                ctx.open(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
            }
            !Settings.canDrawOverlays(ctx) -> Problem("Allow \"Appear on top\" so an always-on display or lock-screen app cannot hide the Stop button.", "Allow") {
                ctx.open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            }
            !ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) ->
                Problem("Stop the phone from putting this app to sleep, which can silence alarms.", "Allow") {
                    ctx.open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
                }
            ctx.getSystemService(AudioManager::class.java).run { getStreamVolume(AudioManager.STREAM_ALARM) <= getStreamMinVolume(AudioManager.STREAM_ALARM) } ->
                Problem("Alarm volume is at its lowest.", "Raise") {
                    ctx.getSystemService(AudioManager::class.java).run {
                        setStreamVolume(AudioManager.STREAM_ALARM, getStreamMaxVolume(AudioManager.STREAM_ALARM) * 3 / 4, AudioManager.FLAG_SHOW_UI)
                    }
                    check++
                }
            else -> null
        }
    } ?: return
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(problem.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Button(problem.fix) { Text(problem.button) }
        }
    }
}

private fun Context.open(action: String, data: Uri? = null) {
    runCatching { startActivity(Intent(action, data).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
        .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
}

/** Asks the launcher to place a widget, so nobody has to dig through the widget picker. */
@Composable
fun AddWidgetButton() {
    val ctx = LocalContext.current
    val manager = remember { AppWidgetManager.getInstance(ctx) }
    if (!manager.isRequestPinAppWidgetSupported) return
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextButton({ open = true }) { Text("Add a widget") } }
    if (open) AlertDialog({ open = false }, confirmButton = { TextButton({ open = false }) { Text("Close") } }, title = { Text("Add a widget") }, text = {
        Column {
            listOf(
                R.string.w_alarms to AlarmsWidget::class.java, R.string.w_clock to ClockWidget::class.java, R.string.w_timer to TimerWidget::class.java,
                R.string.w_stopwatch to StopwatchWidget::class.java, R.string.w_world to WorldWidget::class.java,
            ).forEach { (name, type) ->
                Text(stringResource(name), Modifier.fillMaxWidth().clickable {
                    manager.requestPinAppWidget(ComponentName(ctx, type), null, null)
                    open = false
                }.padding(vertical = 14.dp))
            }
        }
    })
}
