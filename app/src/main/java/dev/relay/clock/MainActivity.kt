package dev.relay.clock

import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.relay.clock.core.Alarm
import dev.relay.clock.core.Clock
import dev.relay.clock.ui.*
import java.time.DayOfWeek

class MainActivity : ComponentActivity() {
    private var tab by mutableIntStateOf(0)
    private var editing by mutableStateOf<Alarm?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent) else tab = savedInstanceState.getInt("tab")
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val alarm = editing
                    if (alarm != null) {
                        BackHandler { editing = null }
                        EditorScreen(alarm, onClose = { editing = null })
                    } else Home()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Clock.update(this) // cheap self-check: re-arms if a "force stop" wiped our alarm
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    @Composable
    private fun Home() {
        val tabs = listOf("Alarm" to Icons.Outlined.Alarm, "World" to Icons.Outlined.Language,
            "Stopwatch" to Icons.Outlined.Timer, "Timer" to Icons.Outlined.HourglassEmpty)
        Scaffold(bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                tabs.forEachIndexed { i, (name, icon) ->
                    NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(name) })
                }
            }
        }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> AlarmsScreen(onEdit = { editing = it }, onNew = { editing = newAlarm() })
                    1 -> WorldScreen()
                    2 -> StopwatchScreen()
                    else -> TimerScreen()
                }
            }
        }
    }

    private fun newAlarm() = Alarm(id = System.currentTimeMillis())

    private fun handle(intent: Intent) {
        // Only the permission-protected alias may create things on behalf of other apps.
        val viaAlias = intent.component?.className?.endsWith("AlarmIntents") == true
        when {
            intent.getBooleanExtra("new", false) -> { tab = 0; editing = newAlarm() }
            intent.hasExtra("tab") -> { tab = intent.getIntExtra("tab", 0).coerceIn(0, 3); editing = null }
            !viaAlias -> Unit
            intent.action == AlarmClock.ACTION_SHOW_ALARMS -> tab = 0
            intent.action == AlarmClock.ACTION_SHOW_TIMERS -> tab = 3
            intent.action == AlarmClock.ACTION_SET_TIMER -> {
                tab = 3
                val s = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, 0)
                if (s in 1..86_400) Clock.startTimer(this, s * 1000L)
            }
            intent.action == AlarmClock.ACTION_SET_ALARM -> {
                tab = 0
                val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
                val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
                // Calendar counts Sunday as 1; java.time counts Monday as 1.
                val days = intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS).orEmpty()
                    .filter { it in 1..7 }.map { DayOfWeek.of((it + 5) % 7 + 1) }.toSet()
                val a = newAlarm().copy(days = days, label = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE).orEmpty().take(60))
                if (hour !in 0..23 || minute !in 0..59) editing = a
                else a.copy(start = hour * 60 + minute).let {
                    if (intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)) Clock.save(this, it) else editing = it
                }
            }
        }
        setIntent(Intent(this, MainActivity::class.java)) // never replay it
    }
}
