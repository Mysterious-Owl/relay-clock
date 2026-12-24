package dev.relay.clock.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import dev.relay.clock.core.ActionReceiver
import dev.relay.clock.ui.*

/** The time widget's own settings, opened from the launcher. */
class ClockStyleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        enableEdgeToEdge()
        setContent {
            val dark = darkChosen()
            LaunchedEffect(dark) { SystemBarStyle.auto(0, 0) { dark }.let { enableEdgeToEdge(it, it) } }
            AppTheme(dark, appState().settings.wallpaperColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { ClockStyleScreen { finish() } }
            }
        }
    }
}

/** Exact values for the quick alarm widget. */
class QuickActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme(darkChosen(), appState().settings.wallpaperColors) {
                QuickDialog(appState().quick, { finish() }) { ActionReceiver.quickSet(this, it); finish() }
            }
        }
    }
}
