package dev.relay.clock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import dev.relay.clock.MainActivity
import dev.relay.clock.R
import dev.relay.clock.core.*
import dev.relay.clock.ui.cityName
import java.time.ZoneId

/**
 * Widgets redraw only when something changes. Ticking digits are TextClock and Chronometer,
 * which the launcher draws while the home screen is visible, so nothing here polls.
 */
open class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(ctx, Store.get(ctx))
}
class ClockWidget : BaseWidget()
class AlarmsWidget : BaseWidget()
class QuickWidget : BaseWidget()
class TimerWidget : BaseWidget()
class StopwatchWidget : BaseWidget()
class WorldWidget : BaseWidget()

object Widgets {
    fun refresh(ctx: Context, s: State) {
        val m = AppWidgetManager.getInstance(ctx) ?: return
        fun put(c: Class<*>, build: () -> RemoteViews) {
            val ids = m.getAppWidgetIds(ComponentName(ctx, c))
            if (ids.isNotEmpty()) m.updateAppWidget(ids, build())
        }
        put(ClockWidget::class.java) { clock(ctx, s) }
        put(AlarmsWidget::class.java) { alarms(ctx, s) }
        put(QuickWidget::class.java) { quick(ctx, s) }
        put(TimerWidget::class.java) { timer(ctx, s) }
        put(StopwatchWidget::class.java) { stopwatch(ctx, s) }
        put(WorldWidget::class.java) { world(ctx, s) }
    }

    private fun views(ctx: Context, layout: Int) = RemoteViews(ctx.packageName, layout)
    private fun RemoteViews.show(id: Int, on: Boolean) = setViewVisibility(id, if (on) View.VISIBLE else View.GONE)

    private fun nextText(ctx: Context, s: State) = when {
        s.waiting.isNotEmpty() && !s.anyOn -> if (s.pausedUntil > 0) "Off until ${Format.dayOf(s.pausedUntil + 1)}" else "All alarms off"
        s.armedAt == 0L -> "No alarms on"
        else -> "${Format.time(ctx, s.armedAt)} ${Format.dayOf(s.armedAt)}"
    }

    private fun clock(ctx: Context, s: State) = views(ctx, R.layout.widget_clock).apply {
        show(R.id.next, s.armedAt != 0L)
        setTextViewText(R.id.next, nextText(ctx, s))
        setOnClickPendingIntent(android.R.id.background, Notify.openApp(ctx, 0))
        // The launcher reuses the old view, so every colour is set each time, including back to the theme's.
        val picture = if (s.settings.clockPicture) ClockPicture.load(ctx) else null
        show(R.id.picture, picture != null)
        setImageViewBitmap(R.id.picture, picture)
        val colour = s.settings.clockColor.takeIf { picture == null }
        setColorStateList(android.R.id.background, "setBackgroundTintList", colour?.let(ColorStateList::valueOf))
        if (picture == null && colour == null) {
            setColor(R.id.date, "setTextColor", R.color.dim)
            setColor(R.id.time, "setTextColor", R.color.ink)
            setColor(R.id.next, "setTextColor", R.color.accent)
        } else {
            val ink = if (picture != null) Color.WHITE else ClockPicture.inkOn(colour!!)
            listOf(R.id.date, R.id.time, R.id.next).forEach { setTextColor(it, ink) }
        }
    }

    private fun alarms(ctx: Context, s: State) = views(ctx, R.layout.widget_alarms).apply {
        setTextViewText(R.id.next, nextText(ctx, s))
        setOnClickPendingIntent(R.id.next, Notify.openApp(ctx, 0))
        setOnClickPendingIntent(R.id.add, PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("new", true).setData(Uri.parse("relay:new")), PendingIntent.FLAG_IMMUTABLE))
        show(R.id.all, s.alarms.isNotEmpty())
        // Off asks for how long, in the app. Back on is safe, so it happens right here.
        val off = s.anyOn && s.waiting.isEmpty()
        setImageViewResource(R.id.all, if (off) R.drawable.ic_all_off else R.drawable.ic_all_on)
        setContentDescription(R.id.all, if (off) "Turn all off" else if (s.waiting.isNotEmpty()) "Turn back on" else "Turn all on")
        setOnClickPendingIntent(R.id.all, if (!off) Notify.action(ctx, "allOn") else PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("allOff", true).setData(Uri.parse("relay:allOff")), PendingIntent.FLAG_IMMUTABLE))
        show(R.id.skip, s.armedAt != 0L && s.anyOn)
        setOnClickPendingIntent(R.id.skip, Notify.action(ctx, "skipNext"))

        val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
        s.alarms.forEach { a ->
            val on = s.isOn(a)
            items.addItem(a.id, views(ctx, R.layout.widget_alarm_row).apply {
                setTextViewText(R.id.time, Format.times(ctx, a))
                show(R.id.label, a.label.isNotBlank())
                setTextViewText(R.id.label, a.label)
                setTextViewText(R.id.detail, listOf(Format.repeat(a), if (a.series) Format.gap(a) else "").filter(String::isNotBlank).joinToString(", "))
                setInt(R.id.card, "setBackgroundResource", if (on) R.drawable.row_on else R.drawable.row_off)
                listOf(R.id.time, R.id.label, R.id.detail).forEach { setColor(it, "setTextColor", if (on) R.color.ink else R.color.dim) }
                setContentDescription(R.id.row, "${listOf(a.label, Format.times(ctx, a), Format.repeat(a)).filter(String::isNotBlank).joinToString(", ")}, ${if (on) "on" else "off"}. Tap to switch.")
                setOnClickFillInIntent(R.id.row, Intent().putExtra("id", a.id))
            })
        }
        setRemoteAdapter(R.id.list, items.build())
        setEmptyView(R.id.list, R.id.empty)
        // Mutable so each row can add its own alarm id. The receiver and the action are fixed here, so nothing else can be asked for.
        setPendingIntentTemplate(R.id.list, PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, ActionReceiver::class.java).setAction("toggle"), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private fun quick(ctx: Context, s: State) = views(ctx, R.layout.widget_quick).apply {
        val q = s.quick
        setTextViewText(R.id.start, Format.minutes(ctx, q.start))
        setTextViewText(R.id.gap, if (q.rings > 1) "${q.gap} min" else "–")
        setTextViewText(R.id.rings, "${q.rings}")
        setTextViewText(R.id.set, if (q.rings > 1) "Set ${q.rings} alarms" else "Set alarm")
        fun step(less: Int, more: Int, what: String, by: Long) {
            setOnClickPendingIntent(less, Notify.action(ctx, what, -by))
            setOnClickPendingIntent(more, Notify.action(ctx, what, by))
        }
        step(R.id.start_less, R.id.start_more, "quickStart", 15)
        step(R.id.gap_less, R.id.gap_more, "quickGap", 5)
        step(R.id.rings_less, R.id.rings_more, "quickRings", 1)
        setOnClickPendingIntent(R.id.set, Notify.action(ctx, "quickSet"))
        // Tapping a number opens the clock for an exact time and gap.
        val exact = PendingIntent.getActivity(ctx, 0, Intent(ctx, QuickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        listOf(R.id.start, R.id.gap, R.id.rings).forEach { setOnClickPendingIntent(it, exact) }
    }

    private fun timer(ctx: Context, s: State) = views(ctx, R.layout.widget_timer).apply {
        val t = s.timers.filter { it.running }.minByOrNull { it.endElapsed } ?: s.timers.firstOrNull()
        show(R.id.presets, t == null); show(R.id.active, t != null)
        setOnClickPendingIntent(R.id.title, Notify.openApp(ctx, 3))
        listOf(R.id.p1 to 1, R.id.p2 to 5, R.id.p3 to 10, R.id.p4 to 25).forEach { (id, min) ->
            setOnClickPendingIntent(id, Notify.action(ctx, "timerStart", min * 60_000L))
        }
        if (t != null) {
            val base = if (t.running) t.endElapsed else SystemClock.elapsedRealtime() + t.remainMs
            setChronometer(R.id.chrono, base, null, t.running)
            setTextViewText(R.id.toggle, if (t.running) "Pause" else "Resume")
            setOnClickPendingIntent(R.id.toggle, Notify.action(ctx, "timerToggle", t.id))
            setOnClickPendingIntent(R.id.cancel, Notify.action(ctx, "timerRemove", t.id))
        }
    }

    private fun stopwatch(ctx: Context, s: State) = views(ctx, R.layout.widget_stopwatch).apply {
        val now = SystemClock.elapsedRealtime()
        setChronometer(R.id.chrono, now - s.stopwatch.elapsed(now), null, s.stopwatch.running)
        setTextViewText(R.id.toggle, if (s.stopwatch.running) "Pause" else if (s.stopwatch.accumulated > 0) "Resume" else "Start")
        setOnClickPendingIntent(R.id.toggle, Notify.action(ctx, "swToggle"))
        setOnClickPendingIntent(R.id.cancel, Notify.action(ctx, "swReset"))
        setOnClickPendingIntent(R.id.title, Notify.openApp(ctx, 2))
    }

    private fun world(ctx: Context, s: State) = views(ctx, R.layout.widget_world).apply {
        setOnClickPendingIntent(android.R.id.background, Notify.openApp(ctx, 1))
        removeAllViews(R.id.cities)
        val zones = s.cities.ifEmpty { listOf(ZoneId.systemDefault().id) }
        zones.take(4).forEach { zone ->
            addView(R.id.cities, views(ctx, R.layout.widget_world_row).apply {
                setTextViewText(R.id.city, cityName(zone))
                setString(R.id.clock, "setTimeZone", zone)
            })
        }
    }
}
