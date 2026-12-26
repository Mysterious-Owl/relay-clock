package dev.relay.clock.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import dev.relay.clock.ring.RingService
import java.time.ZoneId

/** Woken by AlarmManager when something is due. */
class FireReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store.get(ctx)
        if (intent.action == UPCOMING) return Clock.update(ctx)
        if (intent.action == TIMER) {
            val done = s.timers.filter { it.running && it.endElapsed <= SystemClock.elapsedRealtime() }
            if (done.isNotEmpty()) RingService.ring(ctx, timerMs = done.first().totalMs)
            Clock.update(ctx) { it.copy(timers = it.timers - done.toSet()) }
            return
        }
        if (s.armedAt == 0L || s.armedAt > System.currentTimeMillis() + 1000) return Clock.update(ctx)
        RingService.ring(ctx, s.armedIds, s.armedAt)
        Clock.update(ctx) { it.copy(armedAt = 0, armedIds = emptyList(), snoozes = it.snoozes - s.armedIds.toSet()) }
    }

    companion object {
        const val ALARM = "dev.relay.clock.ALARM"
        const val TIMER = "dev.relay.clock.TIMER"
        const val UPCOMING = "dev.relay.clock.UPCOMING"
    }
}

/** Android drops pending alarms on reboot and app update, and local times move with the time zone. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = when (intent.action) {
        Intent.ACTION_TIME_CHANGED -> Clock.clockChanged(ctx)
        Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED -> Clock.update(ctx)
        else -> Unit
    }
}

/** Buttons on widgets and notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0)
        when (intent.getStringExtra("do") ?: intent.action) {
            "toggle" -> Clock.toggle(ctx, id)
            "allOn" -> Clock.allOn(ctx)
            "skipNext" -> Store.get(ctx).let { s -> s.armedIds.forEach { if (it in s.snoozes) Clock.cancelSnooze(ctx, it) else skip(ctx, it, rest = false) } }
            "turnOff" -> {
                val a = Store.get(ctx).alarms.firstOrNull { it.id == id } ?: return
                val at = next(ctx, id)
                Clock.setEnabled(ctx, setOf(id), false)
                if (a.enabled) Notify.turnedOff(ctx, a, at) // a finished alarm that was only snoozed has nothing to turn back on
            }
            "turnOn" -> Clock.setEnabled(ctx, setOf(id), true)
            "skipRing" -> skip(ctx, id, rest = false)
            "skipRest" -> skip(ctx, id, rest = true)
            "undoSkip" -> Clock.undoSkip(ctx, id)
            "unsnooze" -> Clock.cancelSnooze(ctx, id)
            "upcomingDismissed" -> next(ctx, id)?.let { at -> Clock.update(ctx) { it.copy(upcomingDismissed = it.upcomingDismissed + (id to at)) } }
            "quickStart" -> quick(ctx) { it.copy(start = Math.floorMod(it.start + id.toInt(), 1440)) }
            "quickGap" -> quick(ctx) { it.copy(gap = (it.gap + id.toInt()).coerceIn(Schedule.MIN_GAP, 60)) }
            "quickRings" -> quick(ctx) { it.copy(rings = (it.rings + id.toInt()).coerceIn(1, 30)) }
            "quickSet" -> quickSet(ctx, Store.get(ctx).quick)
            "timerStart" -> Clock.startTimer(ctx, id)
            "timerToggle" -> Clock.toggleTimer(ctx, id)
            "timerAdd" -> Clock.extendTimer(ctx, id)
            "timerRemove" -> Clock.removeTimer(ctx, id)
            "swToggle" -> Clock.toggleStopwatch(ctx)
            "swLap" -> if (Store.get(ctx).stopwatch.running) Clock.lap(ctx)
            "swReset" -> Clock.resetStopwatch(ctx)
        }
    }

    /** Skips one ring or the [rest] of the run, and offers to undo it. */
    private fun skip(ctx: Context, id: Long, rest: Boolean) {
        val at = next(ctx, id) ?: return
        if (rest) Clock.stopRest(ctx, id, at) else Clock.skipNext(ctx, id)
        Store.get(ctx).alarms.firstOrNull { it.id == id }?.let { Notify.skipped(ctx, it) }
    }

    private fun next(ctx: Context, id: Long): Long? = Store.get(ctx).run {
        alarms.firstOrNull { it.id == id }?.let { nextRing(it, System.currentTimeMillis(), ZoneId.systemDefault()) }
    }

    private fun quick(ctx: Context, f: (Quick) -> Quick) = Clock.update(ctx) { it.copy(quick = f(it.quick)) }

    companion object {
        /** Sets it and says when it will ring, since the widget has no other room for that. */
        fun quickSet(ctx: Context, q: Quick) {
            val a = Clock.setQuick(ctx, q)
            val first = Schedule.next(a, System.currentTimeMillis(), ZoneId.systemDefault()) ?: return
            val text = "${Format.count(q.rings, "alarm")} set: ${Format.times(ctx, a)}, ${Format.dayOf(first)}"
            Toast.makeText(ctx.applicationContext, text, Toast.LENGTH_LONG).show()
        }
    }
}
