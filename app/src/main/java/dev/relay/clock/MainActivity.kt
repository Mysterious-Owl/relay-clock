package dev.relay.clock

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.relay.clock.core.Alarm
import dev.relay.clock.core.Clock
import dev.relay.clock.core.Format
import dev.relay.clock.core.Store
import dev.relay.clock.ui.*
import kotlinx.coroutines.flow.drop
import java.time.DayOfWeek

/** What is on screen: the editor when there is an [alarm], otherwise a page. */
private data class Screen(val page: String, val alarm: Alarm?) {
    val depth = when { alarm != null -> 3; page == "library" || page == "clock" -> 2; page.isNotEmpty() -> 1; else -> 0 }
}

class MainActivity : ComponentActivity() {
    private var tab by mutableIntStateOf(0)
    private var editing by mutableStateOf<Alarm?>(null)
    private var askOff by mutableStateOf(false) // "turn off all alarms" is asking for how long
    private var page by mutableStateOf("") // "", settings, library, clock or history

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent) else {
            tab = savedInstanceState.getInt("tab")
            page = savedInstanceState.getString("page").orEmpty()
        }
        setContent {
            val dark = darkChosen()
            LaunchedEffect(dark) { SystemBarStyle.auto(0, 0) { dark }.let { enableEdgeToEdge(it, it) } }
            AppTheme(dark, appState().settings.wallpaperColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AnimatedContent(Screen(page, editing), transitionSpec = {
                        // Deeper screens come in from the end and leave the same way.
                        val way = if (targetState.depth >= initialState.depth) 1 else -1
                        (slideInHorizontally { way * it / 6 } + fadeIn(tween(220, 60))) togetherWith (slideOutHorizontally { -way * it / 6 } + fadeOut(tween(120))) using null
                    }, contentKey = { if (it.alarm != null) "edit" else it.page }, label = "screen") { shown ->
                        if (shown.alarm != null) {
                            BackHandler { editing = null }
                            EditorScreen(shown.alarm, onClose = { editing = null })
                        } else when (shown.page) {
                            "settings" -> SettingsScreen({ page = "library" }, { page = "clock" }, { page = "" })
                            "library" -> LibraryScreen { page = "settings" }
                            "clock" -> ClockStyleScreen { page = "settings" }
                            "history" -> HistoryScreen { page = "" }
                            else -> Home()
                        }
                    }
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
        outState.putString("page", page)
    }

    @Composable
    private fun Home() {
        val pager = rememberPagerState(tab) { 4 }
        LaunchedEffect(tab) { if (pager.settledPage != tab) pager.animateScrollToPage(tab) }
        LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { tab = it } }
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                when (i) {
                    0 -> AlarmsScreen({ editing = it }, { editing = newAlarm() }, { page = "settings" }, askOff) { askOff = it }
                    1 -> WorldScreen()
                    2 -> StopwatchScreen { page = "history" }
                    else -> TimerScreen()
                }
            }
            TabBar(pager.currentPage, { pager.currentPage + pager.currentPageOffsetFraction }, Modifier.align(Alignment.BottomCenter)) { tab = it }
        }
    }

    private fun newAlarm() = Store.get(this).settings.defaults.copy(id = System.currentTimeMillis())

    private fun handle(intent: Intent) {
        // Only the permission-protected alias may create things on behalf of other apps.
        val viaAlias = intent.component?.className?.endsWith("AlarmIntents") == true
        when {
            intent.getBooleanExtra("new", false) -> { tab = 0; page = ""; editing = newAlarm() }
            intent.getBooleanExtra("allOff", false) -> { tab = 0; page = ""; editing = null; askOff = true }
            intent.hasExtra("tab") -> { tab = intent.getIntExtra("tab", 0).coerceIn(0, 3); page = ""; editing = null }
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
                // Another app may put anything in the list, so nothing but numbers is taken from it.
                val days = (intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS) as List<*>?).orEmpty()
                    .filterIsInstance<Int>().filter { it in 1..7 }.map { DayOfWeek.of((it + 5) % 7 + 1) }.toSet()
                val a = newAlarm().copy(days = days, label = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE).orEmpty().take(60))
                if (hour !in 0..23 || minute !in 0..59) editing = a
                else a.copy(start = hour * 60 + minute).let {
                    if (intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)) {
                        Clock.save(this, it) // for another app, so say what it did
                        Toast.makeText(this, "Alarm added: ${Format.times(this, it)}, ${Format.repeat(it)}", Toast.LENGTH_LONG).show()
                    } else editing = it
                }
            }
        }
        setIntent(Intent(this, MainActivity::class.java)) // never replay it
    }
}
