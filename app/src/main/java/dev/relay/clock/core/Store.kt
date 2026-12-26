package dev.relay.clock.core

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.ZoneId

/** Runs on elapsedRealtime so changing the clock cannot stretch it. [endWall] is for reboots and display. */
data class CountTimer(
    val id: Long, val totalMs: Long, val remainMs: Long,
    val endElapsed: Long = 0, val endWall: Long = 0, val name: String = "",
) {
    val running get() = endWall != 0L
}

data class Stopwatch(
    val accumulated: Long = 0, val startElapsed: Long = 0, val startWall: Long = 0, val laps: List<Long> = emptyList(),
    /** When this run was first started, for the history. */
    val began: Long = 0,
) {
    val running get() = startWall != 0L
    fun elapsed(nowElapsed: Long) = accumulated + if (running) (nowElapsed - startElapsed).coerceAtLeast(0) else 0
}

/** A timer kept for reuse. */
data class Preset(val id: Long, val name: String, val ms: Long)

/** A saved stopwatch run. */
data class Run(val id: Long, val name: String, val began: Long, val totalMs: Long, val laps: List<Long>)

data class Song(val uri: String, val name: String)

enum class Look { SYSTEM, LIGHT, DARK }

data class Settings(
    /** Template for new alarms. Its sound and vibration also apply to timers. */
    val defaults: Alarm = Alarm(id = 0),
    /** Minutes before a ring to show the upcoming notification; 0 is never, [ALWAYS] is all the time. */
    val upcomingMin: Int = 60,
    val look: Look = Look.SYSTEM,
    val wallpaperColors: Boolean = false,
    /** Phone tones that random sounds must not use. Listing exclusions keeps newly added tones allowed. */
    val blockedTones: Set<String> = emptySet(),
    val songs: List<Song> = emptyList(),
    /** Background of the time widget: a colour, or null to follow the theme. A picture wins over both. */
    val clockColor: Int? = null,
    val clockPicture: Boolean = false,
) {
    companion object { const val ALWAYS = -1 }
}

data class State(
    val alarms: List<Alarm> = emptyList(),
    /** "All off": alarms wait, still remembering that they were on. Timers are unaffected. */
    val paused: Boolean = false,
    /** The last moment of "all off", or 0 when it lasts until switched back on. */
    val pausedUntil: Long = 0,
    /** Alarms added or switched on since "all off" began. They ring all the same. */
    val awake: Set<Long> = emptySet(),
    val snoozes: Map<Long, Long> = emptyMap(),
    val timers: List<CountTimer> = emptyList(),
    val stopwatch: Stopwatch = Stopwatch(),
    val cities: List<String> = listOf("Europe/London", "America/New_York", "Asia/Tokyo"),
    /** What AlarmManager currently holds. */
    val armedAt: Long = 0,
    val armedIds: List<Long> = emptyList(),
    val lastSound: String? = null,
    val bootCount: Int = 0,
    val settings: Settings = Settings(),
    val runs: List<Run> = emptyList(),
    /** Upcoming notifications that were swiped away: alarm id to the ring it was for. */
    val upcomingDismissed: Map<Long, Long> = emptyMap(),
    val quick: Quick = Quick(),
    val presets: List<Preset> = listOf(Preset(1, "Tea", 180_000), Preset(2, "Boil eggs", 600_000), Preset(3, "Nap", 1_200_000), Preset(4, "Focus", 1_500_000)),
) {
    fun isOff(a: Alarm) = paused && a.id !in awake
    fun isOn(a: Alarm) = a.enabled && !isOff(a)
    val anyOn get() = alarms.any(::isOn)

    /** Alarms that "all off" silenced and that "turn back on" brings back. */
    val waiting get() = alarms.filter { it.enabled && isOff(it) }

    fun allOff(until: Long) = copy(paused = true, pausedUntil = until, awake = emptySet(), snoozes = emptyMap())
    fun allBack() = copy(paused = false, pausedUntil = 0, awake = emptySet())

    /** Lets these alarms ring although the others wait. */
    fun wake(ids: Set<Long>) = if (paused) copy(awake = awake + ids) else this

    /** Ends "all off" when its time is up or when nothing is waiting any more. */
    fun settled(now: Long) = if (paused && (pausedUntil in 1..now || waiting.isEmpty())) allBack() else this

    /** From when on this alarm may ring, or null while it is off without an end. */
    private fun from(a: Alarm, now: Long) = if (!isOff(a)) now else if (pausedUntil > 0) maxOf(now, pausedUntil) else null

    /** The next ring of its schedule, leaving out a snooze. */
    fun nextPlanned(a: Alarm, now: Long, zone: ZoneId): Long? = from(a, now)?.let { Schedule.next(a, it, zone) }

    /** When this alarm makes a sound next, counting a snooze. */
    fun nextRing(a: Alarm, now: Long, zone: ZoneId): Long? {
        val from = from(a, now) ?: return null
        return listOfNotNull(Schedule.next(a, from, zone), snoozes[a.id]?.takeIf { it > from }).minOrNull()
    }
}

object Codec {
    private fun <T> JSONArray.list(f: (Int) -> T) = List(length(), f)

    private fun JSONArray.longs() = list { getLong(it) }
    private fun JSONArray.strings() = list { getString(it) }

    private fun json(m: Map<Long, Long>) = JSONObject().apply { m.forEach { (k, v) -> put(k.toString(), v) } }
    private fun JSONObject.longMap() = keys().asSequence().associate { it.toLong() to getLong(it) }

    private fun alarm(a: Alarm): JSONObject =
        JSONObject().put("id", a.id).put("series", a.series).put("start", a.start).put("end", a.end)
            .put("gapMin", a.gapMin).put("gapMax", a.gapMax).put("max", a.maxRings).put("byCount", a.byCount).put("temp", a.temporary)
            .put("days", JSONArray(a.days.map { it.value })).put("dates", JSONArray(a.dates.toList())).put("once", a.onceDay).put("label", a.label)
            .put("on", a.enabled).put("sounds", JSONArray(a.sounds.map { it.name })).putOpt("uri", a.soundUri)
            .put("vibrate", a.vibrate).put("fade", a.fadeIn).put("snooze", a.snoozeMin)
            .put("ring", a.ringMin).put("skip", a.skipUntil)

    private fun sounds(a: JSONObject): Set<SoundMode> {
        val several = a.optJSONArray("sounds")?.strings()
        // Until 0.3 there was only one, and "any" meant the whole library.
        if (several == null) return if (a.getString("sound") == "RANDOM_ANY") setOf(SoundMode.RANDOM_ALARM, SoundMode.RANDOM_RINGTONE, SoundMode.RANDOM_SONG)
            else setOf(SoundMode.valueOf(a.getString("sound")))
        return several.map(SoundMode::valueOf).toSet().ifEmpty { setOf(SoundMode.CHOSEN) }
    }

    private fun alarm(a: JSONObject): Alarm {
        val days = a.getJSONArray("days")
        val old = Alarm(
            id = a.getLong("id"), series = a.getBoolean("series"), start = a.getInt("start"), end = a.getInt("end"),
            gapMin = a.getInt("gapMin"), gapMax = a.getInt("gapMax"), maxRings = a.getInt("max"),
            days = days.list { DayOfWeek.of(days.getInt(it)) }.toSet(), dates = a.optJSONArray("dates")?.longs().orEmpty().toSet(),
            onceDay = a.getLong("once"), label = a.getString("label"), enabled = a.getBoolean("on"),
            sounds = sounds(a), soundUri = if (a.has("uri")) a.getString("uri") else null,
            vibrate = a.getBoolean("vibrate"), fadeIn = a.getBoolean("fade"), snoozeMin = a.getInt("snooze"),
            ringMin = a.getInt("ring"), skipUntil = a.getLong("skip"), byCount = a.optBoolean("byCount"), temporary = a.optBoolean("temp"),
        )
        // Until 0.2 a series had both limits. Keep whichever one was ending it.
        return if (a.has("byCount") || Schedule.offsets(old, old.onceDay).size <= old.maxRings) old else old.copy(byCount = true)
    }

    fun encode(s: State): String = JSONObject().apply {
        put("alarms", JSONArray(s.alarms.map(::alarm)))
        put("paused", s.paused); put("pausedUntil", s.pausedUntil); put("awake", JSONArray(s.awake.toList()))
        put("snoozes", json(s.snoozes))
        put("timers", JSONArray(s.timers.map {
            JSONObject().put("id", it.id).put("total", it.totalMs).put("remain", it.remainMs)
                .put("endE", it.endElapsed).put("endW", it.endWall).put("name", it.name)
        }))
        put("sw", JSONObject().put("acc", s.stopwatch.accumulated).put("startE", s.stopwatch.startElapsed)
            .put("startW", s.stopwatch.startWall).put("laps", JSONArray(s.stopwatch.laps)).put("began", s.stopwatch.began))
        put("cities", JSONArray(s.cities))
        put("armedAt", s.armedAt); put("armedIds", JSONArray(s.armedIds))
        putOpt("lastSound", s.lastSound); put("boot", s.bootCount); put("hushed", json(s.upcomingDismissed))
        put("presets", JSONArray(s.presets.map { JSONObject().put("id", it.id).put("name", it.name).put("ms", it.ms) }))
        put("quick", JSONObject().put("start", s.quick.start).put("gap", s.quick.gap).put("rings", s.quick.rings))
        put("runs", JSONArray(s.runs.map {
            JSONObject().put("id", it.id).put("name", it.name).put("began", it.began).put("total", it.totalMs).put("laps", JSONArray(it.laps))
        }))
        put("settings", s.settings.run {
            JSONObject().put("defaults", alarm(defaults)).put("upcoming", upcomingMin).put("look", look.name).put("wallpaper", wallpaperColors)
                .put("blocked", JSONArray(blockedTones.toList())).putOpt("clockColor", clockColor).put("clockPicture", clockPicture)
                .put("songs", JSONArray(songs.map { JSONObject().put("uri", it.uri).put("name", it.name) }))
        })
    }.toString()

    fun decode(text: String): State {
        val o = JSONObject(text)
        return State(
            alarms = o.getJSONArray("alarms").let { arr -> arr.list { alarm(arr.getJSONObject(it)) } },
            paused = o.getBoolean("paused"),
            snoozes = o.getJSONObject("snoozes").longMap(),
            timers = o.getJSONArray("timers").let { arr -> arr.list { i ->
                arr.getJSONObject(i).run { CountTimer(getLong("id"), getLong("total"), getLong("remain"), getLong("endE"), getLong("endW"), optString("name")) }
            } },
            stopwatch = o.getJSONObject("sw").run {
                val laps = getJSONArray("laps")
                Stopwatch(getLong("acc"), getLong("startE"), getLong("startW"), laps.longs(), optLong("began"))
            },
            cities = o.getJSONArray("cities").let { arr -> arr.list { arr.getString(it) } },
            armedAt = o.getLong("armedAt"),
            armedIds = o.getJSONArray("armedIds").let { arr -> arr.list { arr.getLong(it) } },
            lastSound = if (o.has("lastSound")) o.getString("lastSound") else null,
            bootCount = o.getInt("boot"),
            // Everything below was added after 0.1, so it may be missing after an update.
            pausedUntil = o.optLong("pausedUntil"), awake = o.optJSONArray("awake")?.longs().orEmpty().toSet(),
            upcomingDismissed = o.optJSONObject("hushed")?.longMap().orEmpty(),
            presets = o.optJSONArray("presets")?.let { arr -> arr.list { i -> arr.getJSONObject(i).run { Preset(getLong("id"), getString("name"), getLong("ms")) } } } ?: State().presets,
            quick = o.optJSONObject("quick")?.run { Quick(getInt("start"), getInt("gap"), getInt("rings")) } ?: Quick(),
            runs = o.optJSONArray("runs")?.let { arr -> arr.list { i ->
                arr.getJSONObject(i).run { Run(getLong("id"), getString("name"), getLong("began"), getLong("total"), getJSONArray("laps").longs()) }
            } }.orEmpty(),
            settings = o.optJSONObject("settings")?.run {
                val songs = getJSONArray("songs")
                Settings(
                    defaults = alarm(getJSONObject("defaults")), upcomingMin = getInt("upcoming"), look = Look.valueOf(getString("look")),
                    wallpaperColors = getBoolean("wallpaper"), blockedTones = getJSONArray("blocked").strings().toSet(),
                    clockColor = if (has("clockColor")) getInt("clockColor") else null, clockPicture = optBoolean("clockPicture"),
                    songs = songs.list { i -> songs.getJSONObject(i).run { Song(getString("uri"), getString("name")) } },
                )
            } ?: Settings(),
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
