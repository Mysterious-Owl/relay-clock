package dev.relay.clock.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

enum class SoundMode { CHOSEN, PHONE_RINGTONE, RANDOM_ALARM, RANDOM_RINGTONE, RANDOM_SONG }

/** One alarm. A series is a single alarm that rings many times between [start] and [end]. */
data class Alarm(
    val id: Long,
    val series: Boolean = false,
    /** Minutes after midnight. */
    val start: Int = 7 * 60,
    /** Last minute a series may ring. Earlier than [start] means it runs past midnight. */
    val end: Int = 8 * 60,
    val gapMin: Int = 15,
    val gapMax: Int = 15,
    /** A series ends either at [end], or after [maxRings] rings when this is true. */
    val byCount: Boolean = false,
    val maxRings: Int = 12,
    /** Empty means one time only, on [onceDay]. */
    val days: Set<DayOfWeek> = emptySet(),
    /** Chosen calendar dates, as epoch days. Used instead of [days] when not empty. */
    val dates: Set<Long> = emptySet(),
    val onceDay: Long = 0,
    val label: String = "",
    val enabled: Boolean = true,
    /** Never empty. With several, each ring picks one of them at random. */
    val sounds: Set<SoundMode> = setOf(SoundMode.CHOSEN),
    val soundUri: String? = null,
    val vibrate: Boolean = true,
    val fadeIn: Boolean = true,
    val snoozeMin: Int = 5,
    val ringMin: Int = 5,
    /** Rings at or before this moment are skipped. Drives "skip next" and "stop the rest". */
    val skipUntil: Long = 0,
    /** Delete it once its last ring is over. Only used by one-time alarms. */
    val temporary: Boolean = false,
)

/** What the quick alarm widget is set to. */
data class Quick(val start: Int = 7 * 60, val gap: Int = 10, val rings: Int = 3)

/** All ring-time maths. No Android code, and no stored list of times: everything is derived. */
object Schedule {
    /** Shortest gap between two rings that can be chosen, in minutes. */
    const val MIN_GAP = 5

    /** Offsets in minutes from the start. Random gaps are seeded by date, so they hold still within a day. */
    fun offsets(a: Alarm, epochDay: Long): List<Int> {
        if (!a.series) return listOf(0)
        val span = if (a.byCount) 1439 else Math.floorMod(a.end - a.start, 1440)
        val most = if (a.byCount) a.maxRings.coerceAtLeast(1) else Int.MAX_VALUE
        val lo = a.gapMin.coerceAtLeast(1)
        val hi = a.gapMax.coerceAtLeast(lo)
        val random = Random(a.id * 1_000_003 + epochDay)
        val out = ArrayList<Int>()
        var t = 0
        while (t <= span && out.size < most) {
            out += t
            t += if (lo == hi) lo else random.nextInt(lo, hi + 1)
        }
        return out
    }

    fun ringsOn(a: Alarm, date: LocalDate, zone: ZoneId): List<Long> {
        val first = LocalDateTime.of(date, LocalTime.of(a.start / 60, a.start % 60))
        return offsets(a, date.toEpochDay())
            .map { first.plusMinutes(it.toLong()).atZone(zone).toInstant().toEpochMilli() }
            .distinct().sorted()
    }

    private fun today(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    private fun activeDates(a: Alarm, now: Long, zone: ZoneId): Sequence<LocalDate> =
        if (a.dates.isNotEmpty()) a.dates.sorted().asSequence().map(LocalDate::ofEpochDay)
        else if (a.days.isEmpty()) sequenceOf(LocalDate.ofEpochDay(a.onceDay))
        else {
            // Yesterday covers a series that crosses midnight; 15 days covers a skipped weekly alarm.
            val today = today(now, zone)
            (-1L..15L).asSequence().map { today.plusDays(it) }.filter { it.dayOfWeek in a.days }
        }

    /** First ring strictly after [now], or null when off or finished. */
    fun next(a: Alarm, now: Long, zone: ZoneId): Long? {
        if (!a.enabled) return null
        val after = maxOf(now, a.skipUntil)
        return activeDates(a, now, zone).firstNotNullOfOrNull { d -> ringsOn(a, d, zone).firstOrNull { it > after } }
    }

    /** The run under way at [at], which may be a snooze that falls between two rings. */
    fun runContaining(a: Alarm, at: Long, zone: ZoneId): List<Long> {
        val day = today(at, zone)
        return listOf(day, day.minusDays(1)).map { ringsOn(a, it, zone) }
            .firstOrNull { at in it.first()..it.last() } ?: listOf(at)
    }

    /** Switches an alarm on. One-time alarms get the nearest day that still has a ring left. */
    fun arm(a: Alarm, now: Long, zone: ZoneId): Alarm {
        // Dates that have passed are dropped; if none are left it becomes a one-time alarm.
        val left = a.dates.filterTo(LinkedHashSet()) { d -> ringsOn(a, LocalDate.ofEpochDay(d), zone).last() > now }
        val on = a.copy(enabled = true, skipUntil = 0, dates = left)
        if (left.isNotEmpty()) return on
        if (a.days.isNotEmpty()) return on
        val today = today(now, zone)
        val day = (-1L..1L).map { today.plusDays(it) }.first { d -> ringsOn(on, d, zone).any { it > now } }
        return on.copy(onceDay = day.toEpochDay())
    }

    /** One-time alarm for the next time [start] comes round, removed when it is over. */
    fun quick(q: Quick, template: Alarm, id: Long, now: Long, zone: ZoneId): Alarm {
        val a = template.copy(
            id = id, series = q.rings > 1, start = q.start, byCount = true, maxRings = q.rings, gapMin = q.gap, gapMax = q.gap,
            days = emptySet(), dates = emptySet(), label = "", enabled = true, skipUntil = 0, temporary = true,
        )
        val today = today(now, zone)
        val day = if (ringsOn(a, today, zone).first() > now) today else today.plusDays(1)
        return a.copy(onceDay = day.toEpochDay())
    }

    /** True when a [Alarm.temporary] alarm has nothing left to ring. */
    fun isOver(a: Alarm, now: Long, zone: ZoneId): Boolean =
        a.temporary && a.days.isEmpty() && a.dates.isEmpty() &&
            ringsOn(a, LocalDate.ofEpochDay(a.onceDay), zone).last() <= maxOf(now, a.skipUntil)

    /** How long "off for the day" lasts: before 6 in the morning only today, later tomorrow too. */
    fun dayOffEnd(now: Long, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        return t.toLocalDate().plusDays(if (t.hour < 6) 1 else 2).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    }

    /** Silences [a] up to [until]. One with nothing left after that is switched off, not deleted, so it can be used again. */
    fun rest(a: Alarm, until: Long, now: Long, zone: ZoneId): Alarm {
        if ((next(a, now, zone) ?: return a) > until) return a
        val rested = a.copy(skipUntil = until)
        return if (next(rested, now, zone) == null) a.copy(enabled = false) else rested
    }

    /** Skips exactly one ring; everything after it still happens. */
    fun skipNext(a: Alarm, now: Long, zone: ZoneId): Alarm =
        next(a, now, zone)?.let { a.copy(skipUntil = it) } ?: a

    /** Skips what is left of the run that contains [ring]. */
    fun stopRest(a: Alarm, ring: Long, zone: ZoneId): Alarm =
        a.copy(skipUntil = maxOf(a.skipUntil, runContaining(a, ring, zone).last()))
}
