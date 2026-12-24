package dev.relay.clock.core

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

/** Runs on elapsedRealtime so changing the clock cannot stretch it. [endWall] is for reboots and display. */
data class CountTimer(
    val id: Long, val totalMs: Long, val remainMs: Long,
    val endElapsed: Long = 0, val endWall: Long = 0,
) {
    val running get() = endWall != 0L
}

data class Stopwatch(
    val accumulated: Long = 0, val startElapsed: Long = 0, val startWall: Long = 0, val laps: List<Long> = emptyList(),
) {
    val running get() = startWall != 0L
    fun elapsed(nowElapsed: Long) = accumulated + if (running) (nowElapsed - startElapsed).coerceAtLeast(0) else 0
}

data class State(
    val alarms: List<Alarm> = emptyList(),
    /** Master switch: nothing rings while true. Timers are unaffected. */
    val paused: Boolean = false,
    val snoozes: Map<Long, Long> = emptyMap(),
    val timers: List<CountTimer> = emptyList(),
    val stopwatch: Stopwatch = Stopwatch(),
    val cities: List<String> = listOf("Europe/London", "America/New_York", "Asia/Tokyo"),
    /** What AlarmManager currently holds. */
    val armedAt: Long = 0,
    val armedIds: List<Long> = emptyList(),
    val lastSound: String? = null,
    val bootCount: Int = 0,
)

object Codec {
    private fun <T> JSONArray.list(f: (Int) -> T) = List(length(), f)

    fun encode(s: State): String = JSONObject().apply {
        put("alarms", JSONArray(s.alarms.map { a ->
            JSONObject().put("id", a.id).put("series", a.series).put("start", a.start).put("end", a.end)
                .put("gapMin", a.gapMin).put("gapMax", a.gapMax).put("max", a.maxRings)
                .put("days", JSONArray(a.days.map { it.value })).put("once", a.onceDay).put("label", a.label)
                .put("on", a.enabled).put("sound", a.sound.name).putOpt("uri", a.soundUri)
                .put("vibrate", a.vibrate).put("fade", a.fadeIn).put("snooze", a.snoozeMin)
                .put("ring", a.ringMin).put("skip", a.skipUntil)
        }))
        put("paused", s.paused)
        put("snoozes", JSONObject().apply { s.snoozes.forEach { (k, v) -> put(k.toString(), v) } })
        put("timers", JSONArray(s.timers.map {
            JSONObject().put("id", it.id).put("total", it.totalMs).put("remain", it.remainMs)
                .put("endE", it.endElapsed).put("endW", it.endWall)
        }))
        put("sw", JSONObject().put("acc", s.stopwatch.accumulated).put("startE", s.stopwatch.startElapsed)
            .put("startW", s.stopwatch.startWall).put("laps", JSONArray(s.stopwatch.laps)))
        put("cities", JSONArray(s.cities))
        put("armedAt", s.armedAt); put("armedIds", JSONArray(s.armedIds))
        putOpt("lastSound", s.lastSound); put("boot", s.bootCount)
    }.toString()

    fun decode(text: String): State {
        val o = JSONObject(text)
        return State(
            alarms = o.getJSONArray("alarms").let { arr -> arr.list { i ->
                val a = arr.getJSONObject(i)
                val days = a.getJSONArray("days")
                Alarm(
                    id = a.getLong("id"), series = a.getBoolean("series"), start = a.getInt("start"), end = a.getInt("end"),
                    gapMin = a.getInt("gapMin"), gapMax = a.getInt("gapMax"), maxRings = a.getInt("max"),
                    days = days.list { DayOfWeek.of(days.getInt(it)) }.toSet(), onceDay = a.getLong("once"),
                    label = a.getString("label"), enabled = a.getBoolean("on"),
                    sound = SoundMode.valueOf(a.getString("sound")), soundUri = if (a.has("uri")) a.getString("uri") else null,
                    vibrate = a.getBoolean("vibrate"), fadeIn = a.getBoolean("fade"), snoozeMin = a.getInt("snooze"),
                    ringMin = a.getInt("ring"), skipUntil = a.getLong("skip"),
                )
            } },
            paused = o.getBoolean("paused"),
            snoozes = o.getJSONObject("snoozes").let { j -> j.keys().asSequence().associate { it.toLong() to j.getLong(it) } },
            timers = o.getJSONArray("timers").let { arr -> arr.list { i ->
                arr.getJSONObject(i).run { CountTimer(getLong("id"), getLong("total"), getLong("remain"), getLong("endE"), getLong("endW")) }
            } },
            stopwatch = o.getJSONObject("sw").run {
                val laps = getJSONArray("laps")
                Stopwatch(getLong("acc"), getLong("startE"), getLong("startW"), laps.list { laps.getLong(it) })
            },
            cities = o.getJSONArray("cities").let { arr -> arr.list { arr.getString(it) } },
            armedAt = o.getLong("armedAt"),
            armedIds = o.getJSONArray("armedIds").let { arr -> arr.list { arr.getLong(it) } },
            lastSound = if (o.has("lastSound")) o.getString("lastSound") else null,
            bootCount = o.getInt("boot"),
        )
    }
}

/** Device-protected storage, so alarms can be read after a reboot before the phone is unlocked. */
object Store {
    private val flow = MutableStateFlow(State())
    private var loaded = false

    private fun prefs(ctx: Context) =
        ctx.applicationContext.createDeviceProtectedStorageContext().getSharedPreferences("clock", Context.MODE_PRIVATE)

    @Synchronized
    fun flow(ctx: Context): StateFlow<State> {
        if (!loaded) {
            prefs(ctx).getString("state", null)?.let { flow.value = Codec.decode(it) }
            loaded = true
        }
        return flow
    }

    fun get(ctx: Context): State = flow(ctx).value

    /** Synchronous write: a receiver's process may be killed the moment it returns. */
    @SuppressLint("ApplySharedPref")
    @Synchronized
    fun set(ctx: Context, s: State) {
        if (flow(ctx).value == s) return
        flow.value = s
        prefs(ctx).edit().putString("state", Codec.encode(s)).commit()
    }
}
