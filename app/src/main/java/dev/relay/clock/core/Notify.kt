package dev.relay.clock.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import dev.relay.clock.MainActivity
import dev.relay.clock.R
import dev.relay.clock.ring.Ring
import dev.relay.clock.ring.RingActivity
import dev.relay.clock.ring.RingService
import java.time.Duration
import java.time.ZoneId

object Notify {
    const val RING_ID = 1
    private const val STOPWATCH_ID = 2
    private const val MISSED_ID = 3
    private const val UPCOMING = "upcoming"
    private const val OFF = "off"

    private fun manager(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    private fun builder(ctx: Context, channel: String): NotificationCompat.Builder {
        manager(ctx).createNotificationChannels(listOf(
            NotificationChannel("ringing", "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false); setBypassDnd(true) // RingService plays the sound
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel("running", "Running timers and stopwatch", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel("upcoming", "Upcoming alarms", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel("missed", "Missed alarms", NotificationManager.IMPORTANCE_DEFAULT),
        ))
        return NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat).setColor(ctx.getColor(R.color.accent))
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

    /** A quiet notice for each alarm that rings soon. Tapping it turns that alarm off. */
    fun upcoming(ctx: Context, s: State, now: Long) {
        val nm = manager(ctx)
        val zone = ZoneId.systemDefault()
        val lead = s.settings.upcomingMin
        val due = if (lead == 0) emptyList() else s.alarms.mapNotNull { a -> s.nextRing(a, now, zone)?.let { a to it } }
            .filter { (a, at) -> (lead == Settings.ALWAYS || at - now <= lead * 60_000L) && s.upcomingDismissed[a.id] != at }
            .sortedByDescending { it.second } // the newest notification goes on top, so the soonest alarm is sent last
        val shown = nm.activeNotifications.filter { it.tag == UPCOMING }
        shown.filter { n -> due.none { (a, _) -> a.id.toInt() == n.id } }.forEach { nm.cancel(UPCOMING, it.id) }
        nm.activeNotifications.filter { n -> n.tag == OFF && s.alarms.none { it.id.toInt() == n.id && !it.enabled } }.forEach { nm.cancel(OFF, it.id) }
        nm.cancel(4) // the single notice that 0.3.0 and earlier showed

        due.forEach { (a, at) ->
            val snoozed = s.snoozes[a.id] == at
            val left = Schedule.runContaining(a, at, zone).count { it >= at }
            val again = Schedule.next(Schedule.skipNext(a, now, zone), now, zone) != null
            val rings = if (a.series && !snoozed) "${Format.count(left, "ring")} left, ${Format.gap(a)}" else ""
            val n = builder(ctx, "upcoming")
                .setContentTitle((if (snoozed) "Snoozed to " else "Alarm at ") + "${Format.time(ctx, at)} ${Format.dayOf(at)}")
                .setContentText(listOf("Tap to turn off", a.label, rings).filter(String::isNotBlank).joinToString(" · "))
                .setSilent(true).setOngoing(lead == Settings.ALWAYS).setShowWhen(false).setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setGroup("alarm${a.id}") // a group each, so Android is less eager to fold them into one that has to be opened first
                .setContentIntent(action(ctx, "turnOff", a.id)).setDeleteIntent(action(ctx, "upcomingDismissed", a.id))
                .apply {
                    if (snoozed) addAction(0, "Cancel snooze", action(ctx, "unsnooze", a.id)) else if (again) addAction(0, "Skip", action(ctx, "skipRing", a.id))
                    if (left > 1 && !snoozed) addAction(0, "Skip all $left", action(ctx, "skipRest", a.id))
                }.build()
            // Android drops updates that come too fast, so only changed ones are sent.
            if (shown.none { it.id == a.id.toInt() && sameText(it.notification, n) }) nm.notify(UPCOMING, a.id.toInt(), n)
        }
    }

    private fun sameText(a: Notification, b: Notification): Boolean {
        fun texts(n: Notification) = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT).map { n.extras.getCharSequence(it).toString() } +
            n.actions.orEmpty().map { it.title.toString() } + (n.flags and Notification.FLAG_ONGOING_EVENT).toString()
        return texts(a) == texts(b)
    }

    /** Takes the place of the notice that was tapped, in case the tap was a mistake. */
    fun turnedOff(ctx: Context, a: Alarm) = manager(ctx).notify(
        OFF, a.id.toInt(),
        builder(ctx, "upcoming").setContentTitle("${Format.times(ctx, a)} is off")
            .setContentText(listOf("Tap to turn it back on", a.label).filter(String::isNotBlank).joinToString(" · "))
            .setSilent(true).setShowWhen(false).setTimeoutAfter(10 * 60_000L).setGroup("alarm${a.id}").setContentIntent(action(ctx, "turnOn", a.id)).build(),
    )

    /** Timers stay until cancelled and the stopwatch until reset. Android draws the ticking digits, so they cost nothing. */
    fun ongoing(ctx: Context, s: State) {
        val nm = manager(ctx)
        nm.activeNotifications.filter { it.tag == "timer" && s.timers.none { t -> t.id.toInt() == it.id } }.forEach { nm.cancel("timer", it.id) }
        s.timers.forEach { t ->
            val left = if (t.running) t.endWall - System.currentTimeMillis() else t.remainMs
            val text = "${Format.duration(t.totalMs)}, " + if (t.running) "ends at ${Format.time(ctx, t.endWall)}" else "paused"
            nm.notify("timer", t.id.toInt(), ticking(ctx, 3, t.name.ifBlank { "Timer" }, text, left, down = true, t.running) {
                addAction(0, if (t.running) "Pause" else "Resume", action(ctx, "timerToggle", t.id))
                addAction(0, "+1 min", action(ctx, "timerAdd", t.id))
                addAction(0, "Cancel", action(ctx, "timerRemove", t.id))
            })
        }
        val sw = s.stopwatch
        val shown = sw.elapsed(SystemClock.elapsedRealtime())
        if (!sw.running && shown == 0L) return nm.cancel(STOPWATCH_ID)
        val lap = if (sw.laps.isEmpty()) "" else "Lap ${sw.laps.size + 1}, "
        val text = lap + if (sw.running) "started at ${Format.time(ctx, if (sw.began > 0) sw.began else System.currentTimeMillis() - shown)}" else "paused"
        nm.notify(STOPWATCH_ID, ticking(ctx, 2, "Stopwatch", text.replaceFirstChar(Char::uppercase), shown, down = false, sw.running) {
            addAction(0, if (sw.running) "Pause" else "Resume", action(ctx, "swToggle"))
            if (sw.running) addAction(0, "Lap", action(ctx, "swLap")) else addAction(0, "Reset", action(ctx, "swReset"))
        })
    }

    /** [ms] is the time left when counting [down], or the time passed. */
    private fun ticking(
        ctx: Context, tab: Int, title: String, text: String, ms: Long, down: Boolean, running: Boolean, actions: NotificationCompat.Builder.() -> Unit,
    ): Notification {
        val base = SystemClock.elapsedRealtime() + if (down) ms else -ms // when the time shown is zero
        val b = builder(ctx, "running").setContentTitle(title).setContentText(text).setShowWhen(false)
            .setOngoing(true).setSilent(true).setRequestPromotedOngoing(true).setContentIntent(openApp(ctx, tab))
            .setCategory(if (down) NotificationCompat.CATEGORY_PROGRESS else NotificationCompat.CATEGORY_STOPWATCH).apply(actions)
        if (Build.VERSION.SDK_INT >= 37) { // This style shows the label in place of the text.
            val format = Notification.Metric.TimeDifference.FORMAT_CHRONOMETER
            val still = Duration.ofMillis(ms.coerceAtLeast(0))
            val time = when {
                down && running -> Notification.Metric.TimeDifference.forTimer(base, format)
                down -> Notification.Metric.TimeDifference.forPausedTimer(still, format)
                running -> Notification.Metric.TimeDifference.forStopwatch(base, format)
                else -> Notification.Metric.TimeDifference.forPausedStopwatch(still, format)
            }
            return Notification.Builder.recoverBuilder(ctx, b.build())
                .setStyle(Notification.MetricStyle().addMetric(Notification.Metric(time, text)).setCriticalMetric(0)).build()
        }
        val view = RemoteViews(ctx.packageName, R.layout.notif_ticking).apply {
            setTextViewText(R.id.title, title)
            setTextViewText(R.id.text, text)
            setChronometerCountDown(R.id.chrono, down)
            setChronometer(R.id.chrono, base, null, running)
        }
        return b.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomContentView(view).setCustomBigContentView(view).build()
    }
}
