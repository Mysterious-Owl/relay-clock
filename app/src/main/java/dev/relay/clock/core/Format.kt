package dev.relay.clock.core

import android.content.Context
import android.text.format.DateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object Format {
    fun count(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"

    private fun clock(ctx: Context) = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a", Locale.getDefault())

    fun time(ctx: Context, ms: Long): String = clock(ctx).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
    fun time(ctx: Context, zoned: ZonedDateTime): String = clock(ctx).format(zoned)
    fun minutes(ctx: Context, m: Int): String = clock(ctx).format(LocalTime.of(m / 60, m % 60))

    /** "6h 12m", "8m", "45s". */
    fun duration(ms: Long): String {
        val s = (ms + 500) / 1000
        val parts = listOfNotNull(
            (s / 86400).takeIf { it > 0 }?.let { "${it}d" }, (s / 3600 % 24).takeIf { it > 0 }?.let { "${it}h" },
            (s / 60 % 60).takeIf { it > 0 }?.let { "${it}m" }, (s % 60).takeIf { it > 0 && s < 3600 }?.let { "${it}s" },
        )
        return parts.take(2).joinToString(" ").ifEmpty { "0s" }
    }

    /** Time until a ring, rounded up to whole minutes. */
    fun until(ms: Long): String = duration(((ms + 59_999) / 60_000).coerceAtLeast(1) * 60_000)

    fun countdown(ms: Long): String = hms((ms.coerceAtLeast(0) + 999) / 1000)
    fun stopwatch(ms: Long): String = "%s.%02d".format(Locale.ROOT, hms(ms / 1000), ms / 10 % 100)
    private fun hms(s: Long) = if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
        else "%02d:%02d".format(Locale.ROOT, s / 60, s % 60)

    fun days(days: Set<DayOfWeek>): String = when {
        days.isEmpty() -> "Once"
        days.size == 7 -> "Every day"
        days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "Weekends"
        days.size == 5 && DayOfWeek.SATURDAY !in days && DayOfWeek.SUNDAY !in days -> "Weekdays"
        else -> days.sorted().joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
    }

    /** When an alarm repeats: "Once", "Weekdays", "25 Dec, 1 Jan". */
    fun repeat(a: Alarm): String {
        if (a.dates.isEmpty()) return days(a.days)
        val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
        val shown = a.dates.sorted().take(3).joinToString(", ") { LocalDate.ofEpochDay(it).format(fmt) }
        return if (a.dates.size > 3) "$shown and ${a.dates.size - 3} more" else shown
    }

    fun dateTime(ctx: Context, ms: Long): String =
        DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())) + ", " + time(ctx, ms)

    fun dayOf(ms: Long): String {
        val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
        return when (d.toEpochDay() - LocalDate.now().toEpochDay()) {
            0L -> "today"
            1L -> "tomorrow"
            else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
        }
    }

    fun times(ctx: Context, a: Alarm): String =
        if (!a.series) minutes(ctx, a.start)
        else if (!a.byCount) "${minutes(ctx, a.start)} – ${minutes(ctx, a.end)}"
        else if (a.gapMin == a.gapMax) "${minutes(ctx, a.start)} – ${minutes(ctx, (a.start + Schedule.offsets(a, 0).last()) % 1440)}"
        else "From ${minutes(ctx, a.start)}" // random gaps end at a different time each day

    fun gap(a: Alarm): String = if (a.gapMin == a.gapMax) "every ${a.gapMin} min" else "every ${a.gapMin}–${a.gapMax} min"
}
