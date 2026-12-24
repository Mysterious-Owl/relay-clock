package dev.relay.clock.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.relay.clock.ring.RingService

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
            "pauseAll" -> Clock.setPaused(ctx, !Store.get(ctx).paused)
            "skipNext" -> Store.get(ctx).let { s -> s.armedIds.forEach { if (it in s.snoozes) Clock.cancelSnooze(ctx, it) else Clock.skipNext(ctx, it) } }
            "skipAll" -> Store.get(ctx).let { s -> s.armedIds.forEach { Clock.stopRest(ctx, it, s.armedAt) } }
            "upcomingDismissed" -> Clock.update(ctx) { it.copy(upcomingDismissed = id) }
            "timerStart" -> Clock.startTimer(ctx, id)
            "timerToggle" -> Clock.toggleTimer(ctx, id)
            "timerAdd" -> Clock.extendTimer(ctx, id)
            "timerRemove" -> Clock.removeTimer(ctx, id)
            "swToggle" -> Clock.toggleStopwatch(ctx)
            "swLap" -> if (Store.get(ctx).stopwatch.running) Clock.lap(ctx)
            "swReset" -> Clock.resetStopwatch(ctx)
        }
    }
}
