package dev.relay.clock.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import dev.relay.clock.MainActivity
import dev.relay.clock.R
import dev.relay.clock.ring.Ring
import dev.relay.clock.ring.RingActivity
import dev.relay.clock.ring.RingService
import java.time.ZoneId

object Notify {
    const val RING_ID = 1
    private const val STOPWATCH_ID = 2
    private const val MISSED_ID = 3
    private const val UPCOMING_ID = 4

    private fun manager(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    private fun builder(ctx: Context, channel: String): NotificationCompat.Builder {
        manager(ctx).createNotificationChannels(listOf(
            NotificationChannel("ringing", "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false); setBypassDnd(true) // RingService plays the sound
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel("running", "Running timers and stopwatch", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel("upcoming", "Upcoming alarm", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel("missed", "Missed alarms", NotificationManager.IMPORTANCE_DEFAULT),
        ))
        return NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat).setColor(0xFFFF8A4C.toInt())
    }

    fun openApp(ctx: Context, tab: Int): PendingIntent = PendingIntent.getActivity(
        ctx, tab, Intent(ctx, MainActivity::class.java).putExtra("tab", tab).setData(Uri.parse("relay:tab/$tab")),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun action(ctx: Context, what: String, id: Long = 0): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, ActionReceiver::class.java).setAction(what).putExtra("id", id).setData(Uri.parse("relay:$what/$id")),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun ringing(ctx: Context, r: Ring): Notification {
        val screen = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        fun service(action: String) = PendingIntent.getService(ctx, 0, RingService.command(ctx, action), PendingIntent.FLAG_IMMUTABLE)
        val title = if (r.isTimer) "Timer done" else r.label.ifBlank { "Alarm" } + " · " + Format.time(ctx, r.at)
        return builder(ctx, "ringing")
            .setContentTitle(title)
            .setContentText(if (r.count > 1) "Ring ${r.index} of ${r.count}" else if (r.isTimer) Format.duration(r.timerMs) else "Ringing now")
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true).setContentIntent(screen).setFullScreenIntent(screen, true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (r.snoozeMin > 0) addAction(0, "Snooze", service(RingService.SNOOZE))
                addAction(0, "Stop", service(RingService.STOP))
                if (r.left > 0) addAction(0, "Stop all ${r.left + 1}", service(RingService.STOP_REST))
            }.build()
    }

    fun missed(ctx: Context, at: Long, label: String) = manager(ctx).notify(
        MISSED_ID,
        builder(ctx, "missed").setContentTitle("Missed alarm").setAutoCancel(true).setContentIntent(openApp(ctx, 0))
            .setContentText(listOf(Format.time(ctx, at), label).filter(String::isNotBlank).joinToString(" · ")).build(),
    )

    /** A quiet "next alarm" notice with skip buttons. */
    fun upcoming(ctx: Context, s: State, now: Long) {
        val at = s.armedAt
        val lead = s.settings.upcomingMin
        val due = lead == Settings.ALWAYS || at - now <= lead * 60_000L
        val a = s.alarms.firstOrNull { it.id in s.armedIds }
        if (at <= now || lead == 0 || !due || a == null || s.upcomingDismissed == at) return manager(ctx).cancel(UPCOMING_ID)
        val snoozed = s.snoozes[a.id] == at
        val left = Schedule.runContaining(a, at, ZoneId.systemDefault()).count { it >= at }
        manager(ctx).notify(UPCOMING_ID, builder(ctx, "upcoming")
            .setContentTitle((if (snoozed) "Snoozed to " else "Alarm at ") + "${Format.time(ctx, at)} ${Format.dayOf(at)}")
            .setContentText(listOf(a.label, if (a.series && !snoozed) "$left rings left, ${Format.gap(a)}" else "").filter(String::isNotBlank).joinToString(" · ").ifEmpty { null })
            .setSilent(true).setOngoing(lead == Settings.ALWAYS).setShowWhen(false).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openApp(ctx, 0)).setDeleteIntent(action(ctx, "upcomingDismissed", at))
            .addAction(0, if (snoozed) "Cancel snooze" else "Skip", action(ctx, "skipNext"))
            .apply { if (a.series && left > 1 && !snoozed) addAction(0, "Skip all $left", action(ctx, "skipAll")) }.build())
    }

    /** Android draws the ticking digits itself, so these cost nothing while they are showing. */
    fun ongoing(ctx: Context, s: State) {
        val nm = manager(ctx)
        val running = s.timers.filter { it.running }
        nm.activeNotifications.filter { it.tag == "timer" && running.none { t -> t.id.toInt() == it.id } }.forEach { nm.cancel("timer", it.id) }
        running.forEach { t ->
            nm.notify("timer", t.id.toInt(), builder(ctx, "running").setContentTitle("Timer · ${Format.duration(t.totalMs)}")
                .setWhen(t.endWall).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true)
                .setOngoing(true).setSilent(true).setRequestPromotedOngoing(true).setContentIntent(openApp(ctx, 3))
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(0, "Pause", action(ctx, "timerToggle", t.id))
                .addAction(0, "+1 min", action(ctx, "timerAdd", t.id))
                .addAction(0, "Cancel", action(ctx, "timerRemove", t.id)).build())
        }
        val sw = s.stopwatch
        if (!sw.running) nm.cancel(STOPWATCH_ID)
        else nm.notify(STOPWATCH_ID, builder(ctx, "running").setContentTitle("Stopwatch")
            .setContentText(if (sw.laps.isEmpty()) null else "Lap ${sw.laps.size + 1}")
            .setWhen(System.currentTimeMillis() - sw.elapsed(SystemClock.elapsedRealtime())).setUsesChronometer(true).setShowWhen(true)
            .setOngoing(true).setSilent(true).setRequestPromotedOngoing(true).setContentIntent(openApp(ctx, 2))
            .addAction(0, "Pause", action(ctx, "swToggle")).addAction(0, "Lap", action(ctx, "swLap")).build())
    }
}
