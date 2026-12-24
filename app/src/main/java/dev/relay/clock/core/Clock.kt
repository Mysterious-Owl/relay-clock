package dev.relay.clock.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import dev.relay.clock.MainActivity
import dev.relay.clock.ring.RingService
import dev.relay.clock.widget.Widgets
import java.time.ZoneId

/**
 * Every change to the app's state goes through [update], which saves it and hands Android the
 * single next wake-up. Nothing of ours runs between wake-ups: no service, no polling, no jobs.
 */
object Clock {
    private const val LATE_LIMIT = 10 * 60_000L

    @Synchronized
    fun update(ctx: Context, change: (State) -> State = { it }) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        var s = rebase(ctx, change(Store.get(ctx)), now)

        // A ring that came due but was never delivered (phone was off, or this update raced it).
        val overdue = if (s.armedAt in 1..now && !s.paused) s.armedIds.filter { id ->
            id in s.snoozes || s.alarms.any { it.id == id && it.enabled && it.skipUntil < s.armedAt }
        } else emptyList()
        val late = overdue.isNotEmpty() && now - s.armedAt < LATE_LIMIT
        if (overdue.isNotEmpty() && !late) {
            Notify.missed(ctx, s.armedAt, s.alarms.firstOrNull { it.id in overdue }?.label.orEmpty())
        }

        if (!late) s = s.copy(
            snoozes = s.snoozes.filterValues { it > now }, upcomingDismissed = s.upcomingDismissed.filterValues { it > now },
            alarms = s.alarms.map { if (it.enabled && Schedule.next(it, now, zone) == null) it.copy(enabled = false) else it }
                .filterNot { it.id !in s.snoozes && it.id !in RingService.busy && Schedule.isOver(it, now, zone) },
        )

        val am = ctx.getSystemService(AlarmManager::class.java)
        s = if (late) {
            setAlarm(ctx, am, now + 500)
            s.copy(armedIds = overdue)
        } else {
            val at = nextRing(s, now, zone)
            if (at == null) am.cancel(fire(ctx, FireReceiver.ALARM)) else setAlarm(ctx, am, at)
            s.copy(armedAt = at ?: 0, armedIds = if (at == null) emptyList() else idsAt(s, at, now, zone))
        }

        // Not a wake-up: the notice waits until the phone is awake anyway, so it costs no battery.
        val lead = s.settings.upcomingMin * 60_000L
        val notice = fire(ctx, FireReceiver.UPCOMING)
        val noticeAt = if (lead > 0) s.alarms.mapNotNull { a -> s.nextRing(a, now, zone)?.minus(lead) }.filter { it > now }.minOrNull() else null
        if (noticeAt != null) am.setExact(AlarmManager.RTC, noticeAt, notice) else am.cancel(notice)

        val timerEnd = s.timers.filter { it.running }.minOfOrNull { it.endElapsed }
        val timerFire = fire(ctx, FireReceiver.TIMER)
        if (timerEnd == null) am.cancel(timerFire)
        else am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timerEnd, timerFire)

        Store.set(ctx, s)
        Notify.ongoing(ctx, s)
        Notify.upcoming(ctx, s, now)
        Widgets.refresh(ctx, s)
    }

    fun nextRing(s: State, now: Long, zone: ZoneId): Long? =
        if (s.paused) null
        else (s.alarms.mapNotNull { Schedule.next(it, now, zone) } + s.snoozes.values.filter { it > now }).minOrNull()

    private fun idsAt(s: State, at: Long, now: Long, zone: ZoneId) =
        s.alarms.filter { Schedule.next(it, now, zone) == at || s.snoozes[it.id] == at }.map { it.id }

    private fun setAlarm(ctx: Context, am: AlarmManager, at: Long) {
        val show = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), fire(ctx, FireReceiver.ALARM))
    }

    private fun fire(ctx: Context, action: String) = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, FireReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
    )

    /** elapsedRealtime restarts at zero on boot, so running timers are carried over by wall clock. */
    private fun rebase(ctx: Context, s: State, now: Long): State {
        val boot = SystemSettings.Global.getInt(ctx.contentResolver, SystemSettings.Global.BOOT_COUNT, 0)
        if (boot == s.bootCount) return s
        val e = SystemClock.elapsedRealtime()
        return if (s.bootCount == 0) s.copy(bootCount = boot) else s.copy(
            bootCount = boot,
            timers = s.timers.map { if (it.running) it.copy(endElapsed = e + (it.endWall - now).coerceAtLeast(0)) else it },
            stopwatch = s.stopwatch.run {
                if (running) copy(accumulated = accumulated + (now - startWall).coerceAtLeast(0), startElapsed = e, startWall = now) else this
            },
        )
    }

    // --- Alarms ---

    private fun editAlarm(ctx: Context, id: Long, f: (Alarm) -> Alarm) =
        update(ctx) { s -> s.copy(alarms = s.alarms.map { if (it.id == id) f(it) else it }) }

    fun save(ctx: Context, a: Alarm) = update(ctx) { old ->
        val s = old.unpaused()
        val armed = Schedule.arm(if (a.days.isEmpty() && a.dates.isEmpty()) a else a.copy(temporary = false), System.currentTimeMillis(), ZoneId.systemDefault())
        s.copy(
            alarms = (s.alarms.filter { it.id != a.id } + armed).sortedWith(compareBy({ it.start }, { it.id })),
            snoozes = s.snoozes - a.id,
        )
    }

    /** Sets the quick alarm and returns it. Tapping twice does not add it twice. */
    fun setQuick(ctx: Context, q: Quick): Alarm {
        val now = System.currentTimeMillis()
        val new = Schedule.quick(q, Store.get(ctx).settings.defaults, now, now, ZoneId.systemDefault())
        update(ctx) { old ->
            val s = old.unpaused()
            val rest = s.alarms.filterNot { it.temporary && it.copy(id = new.id, enabled = true, skipUntil = 0) == new }
            s.copy(alarms = (rest + new).sortedWith(compareBy({ it.start }, { it.id })), quick = q)
        }
        return new
    }

    fun delete(ctx: Context, ids: Set<Long>) =
        update(ctx) { s -> s.copy(alarms = s.alarms.filter { it.id !in ids }, snoozes = s.snoozes - ids) }

    fun setEnabled(ctx: Context, ids: Set<Long>, on: Boolean) = update(ctx) { old ->
        val s = if (on) old.unpaused() else old
        val now = System.currentTimeMillis()
        s.copy(snoozes = s.snoozes - ids, alarms = s.alarms.map {
            if (it.id !in ids || it.enabled == on) it
            else if (on) Schedule.arm(it, now, ZoneId.systemDefault()) else it.copy(enabled = false)
        })
    }

    fun settings(ctx: Context, change: (Settings) -> Settings) =
        update(ctx) { it.copy(settings = change(it.settings)) }

    fun toggle(ctx: Context, id: Long) = update(ctx) { old ->
        val s = old.unpaused()
        s.copy(snoozes = s.snoozes - id, alarms = s.alarms.map {
            if (it.id != id) it
            else if (it.enabled) it.copy(enabled = false)
            else Schedule.arm(it, System.currentTimeMillis(), ZoneId.systemDefault())
        })
    }

    /** Silences every alarm up to [until]. */
    fun restAll(ctx: Context, until: Long) = update(ctx) { s ->
        s.copy(snoozes = s.snoozes.filterValues { it > until }, alarms = s.alarms.map { Schedule.rest(it, until, System.currentTimeMillis(), ZoneId.systemDefault()) })
    }

    fun allOff(ctx: Context) = update(ctx) { s -> s.copy(snoozes = emptyMap(), alarms = s.alarms.map { it.copy(enabled = false) }) }

    /** Off keeps which alarms were on, so on brings the same ones back. If none were, it switches on every alarm. */
    fun switchAll(ctx: Context) {
        if (Store.get(ctx).anyOn) return setPaused(ctx, true)
        update(ctx) { s ->
            s.copy(paused = false, alarms = if (s.alarms.any { it.enabled }) s.alarms else s.alarms.map {
                Schedule.arm(it, System.currentTimeMillis(), ZoneId.systemDefault())
            })
        }
    }

    fun setPaused(ctx: Context, paused: Boolean) = update(ctx) { it.copy(paused = paused, snoozes = emptyMap()) }

    fun skipNext(ctx: Context, id: Long) =
        editAlarm(ctx, id) { Schedule.skipNext(it, System.currentTimeMillis(), ZoneId.systemDefault()) }

    fun undoSkip(ctx: Context, id: Long) = editAlarm(ctx, id) { it.copy(skipUntil = 0) }

    fun cancelSnooze(ctx: Context, id: Long) = update(ctx) { it.copy(snoozes = it.snoozes - id) }

    /** Ends today's run of a series; tomorrow is untouched. */
    fun stopRest(ctx: Context, id: Long, ring: Long) = update(ctx) { s ->
        s.copy(snoozes = s.snoozes - id, alarms = s.alarms.map {
            if (it.id == id) Schedule.stopRest(it, ring, ZoneId.systemDefault()) else it
        })
    }

    // --- Timers ---

    fun startTimer(ctx: Context, ms: Long, name: String = "") = update(ctx) {
        it.copy(timers = it.timers + run(CountTimer(System.currentTimeMillis(), ms, ms, name = name)))
    }

    private fun run(t: CountTimer) = t.copy(
        endElapsed = SystemClock.elapsedRealtime() + t.remainMs, endWall = System.currentTimeMillis() + t.remainMs,
    )

    private fun hold(t: CountTimer) = t.copy(
        remainMs = (t.endElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0), endElapsed = 0, endWall = 0,
    )

    private fun editTimer(ctx: Context, id: Long, f: (CountTimer) -> CountTimer) =
        update(ctx) { s -> s.copy(timers = s.timers.map { if (it.id == id) f(it) else it }) }

    fun toggleTimer(ctx: Context, id: Long) = editTimer(ctx, id) { if (it.running) hold(it) else run(it) }

    fun extendTimer(ctx: Context, id: Long, ms: Long = 60_000) = editTimer(ctx, id) {
        val paused = if (it.running) hold(it) else it
        val longer = paused.copy(remainMs = paused.remainMs + ms, totalMs = maxOf(it.totalMs, paused.remainMs + ms))
        if (it.running) run(longer) else longer
    }

    fun removeTimer(ctx: Context, id: Long) = update(ctx) { s -> s.copy(timers = s.timers.filter { it.id != id }) }

    // --- Stopwatch ---

    fun toggleStopwatch(ctx: Context) = update(ctx) { s ->
        val e = SystemClock.elapsedRealtime()
        s.copy(stopwatch = s.stopwatch.run {
            if (running) copy(accumulated = elapsed(e), startElapsed = 0, startWall = 0)
            else System.currentTimeMillis().let { copy(startElapsed = e, startWall = it, began = if (began == 0L) it else began) }
        })
    }

    fun lap(ctx: Context) = update(ctx) { s ->
        s.copy(stopwatch = s.stopwatch.run { copy(laps = laps + elapsed(SystemClock.elapsedRealtime())) })
    }

    fun resetStopwatch(ctx: Context) = update(ctx) { it.copy(stopwatch = Stopwatch()) }

    /** Moves the finished run into the history and clears the stopwatch. */
    fun saveRun(ctx: Context, name: String) = update(ctx) { s ->
        val w = s.stopwatch
        val now = System.currentTimeMillis()
        val total = w.elapsed(SystemClock.elapsedRealtime())
        s.copy(runs = listOf(Run(now, name, if (w.began > 0) w.began else now - total, total, w.laps)) + s.runs, stopwatch = Stopwatch())
    }

    fun renameRun(ctx: Context, id: Long, name: String) =
        update(ctx) { s -> s.copy(runs = s.runs.map { if (it.id == id) it.copy(name = name) else it }) }

    fun deleteRuns(ctx: Context, ids: Set<Long>) = update(ctx) { s -> s.copy(runs = s.runs.filter { it.id !in ids }) }

    /** After the user changes the date or time, re-derive displayed end times from the steady clock. */
    fun clockChanged(ctx: Context) = update(ctx) { s ->
        val boot = SystemSettings.Global.getInt(ctx.contentResolver, SystemSettings.Global.BOOT_COUNT, 0)
        if (boot != s.bootCount) return@update s
        val shift = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        s.copy(
            timers = s.timers.map { if (it.running) it.copy(endWall = it.endElapsed + shift) else it },
            stopwatch = s.stopwatch.run { if (running) copy(startWall = startElapsed + shift) else this },
        )
    }
}
