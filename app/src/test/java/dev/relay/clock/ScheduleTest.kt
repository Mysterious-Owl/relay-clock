package dev.relay.clock

import dev.relay.clock.core.*
import dev.relay.clock.ring.Sounds
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ScheduleTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(d: Int, h: Int, m: Int, z: ZoneId = zone) =
        LocalDateTime.of(2026, 12, d, h, m).atZone(z).toInstant().toEpochMilli()
    private val series = Alarm(id = 7, series = true, start = 300, end = 480, byCount = true, maxRings = 12)

    @Test fun `a series set by count stops after 12 rings`() {
        assertEquals((0 until 12).map { it * 15 }, Schedule.offsets(series, 1))
    }
    @Test fun `a series set by end time includes it and ignores the count`() {
        assertEquals(13, Schedule.offsets(series.copy(byCount = false), 1).size)
        assertEquals(180, Schedule.offsets(series.copy(byCount = false), 1).last())
        assertTrue(Schedule.offsets(series.copy(gapMin = 60, gapMax = 60, maxRings = 60), 1).last() < 1440) // never runs into the next day's run
    }
    @Test fun `random gaps stay in range, hold still within a day and differ between days`() {
        val r = series.copy(gapMin = 10, gapMax = 15)
        val runs = (0L..400L).map { Schedule.offsets(r, it) }
        runs.forEach { run ->
            assertTrue(run.size <= 12 && run.last() <= 180)
            assertTrue(run.zipWithNext { a, b -> b - a }.all { it in 10..15 })
        }
        assertEquals((10..15).toSet(), runs.flatMap { it.zipWithNext { a, b -> b - a } }.toSet())
        assertEquals(runs[3], Schedule.offsets(r, 3))
        assertTrue(runs.toSet().size > 350)
    }
    @Test fun `stepping through a one time series visits every ring then ends`() {
        val a = Schedule.arm(series, at(24, 22, 0), zone)
        var now = at(24, 22, 0); val seen = ArrayList<Long>()
        while (true) { now = Schedule.next(a, now, zone) ?: break; seen += now }
        assertEquals(12, seen.size); assertEquals(at(25, 5, 0), seen.first()); assertEquals(at(25, 7, 45), seen.last())
    }
    @Test fun `switching on mid series keeps the rings left today`() {
        assertEquals(at(24, 5, 45), Schedule.next(Schedule.arm(series, at(24, 5, 31), zone), at(24, 5, 31), zone))
    }
    @Test fun `series across midnight continues on the next day`() {
        val a = series.copy(start = 1410, end = 60, byCount = false, days = setOf(DayOfWeek.THURSDAY)) // Dec 24 is a Thursday
        assertEquals(at(25, 0, 15), Schedule.next(a, at(25, 0, 1), zone))
        assertEquals(at(31, 23, 30), Schedule.next(a, at(25, 1, 0), zone))
    }
    @Test fun `skip next drops one ring only`() {
        val a = series.copy(days = DayOfWeek.entries.toSet())
        assertEquals(at(24, 5, 15), Schedule.next(Schedule.skipNext(a, at(24, 1, 0), zone), at(24, 1, 0), zone))
        val weekly = Alarm(1, start = 420, days = setOf(DayOfWeek.FRIDAY))
        assertEquals(LocalDateTime.of(2027, 1, 1, 7, 0).atZone(zone).toInstant().toEpochMilli(),
            Schedule.next(Schedule.skipNext(weekly, at(24, 12, 0), zone), at(24, 12, 0), zone))
    }
    @Test fun `stop the rest resumes tomorrow`() {
        val a = Schedule.stopRest(series.copy(days = DayOfWeek.entries.toSet()), at(24, 5, 30), zone)
        assertEquals(at(25, 5, 0), Schedule.next(a, at(24, 5, 31), zone))
    }
    @Test fun `spring clock change never rings twice at once`() {
        val ny = ZoneId.of("America/New_York")
        val rings = Schedule.ringsOn(series.copy(start = 90, end = 240, byCount = false), LocalDate.of(2026, 3, 8), ny)
        assertEquals(rings.distinct().sorted(), rings)
    }
    @Test fun `state survives saving and loading`() {
        val s = State(
            alarms = listOf(series.copy(days = setOf(DayOfWeek.MONDAY), label = "Up \"now\"", soundUri = "content://x", sounds = setOf(SoundMode.PHONE_RINGTONE, SoundMode.RANDOM_ALARM))),
            snoozes = mapOf(7L to 99L), timers = listOf(CountTimer(1, 2, 3, 4, 5)),
            stopwatch = Stopwatch(1, 2, 3, listOf(4, 5)), armedAt = 9, armedIds = listOf(7), lastSound = "a", bootCount = 2, paused = true, pausedUntil = 6, awake = setOf(7L))
        val full = s.copy(
            alarms = s.alarms.map { it.copy(dates = setOf(20811L, 20815L), temporary = true) }, runs = listOf(Run(1, "5k", 2, 3, listOf(4L))), upcomingDismissed = mapOf(7L to 8L),
            settings = Settings(Alarm(0, vibrate = false), Settings.ALWAYS, Look.DARK, true, setOf("t"), listOf(Song("u", "n")), -5, true), quick = Quick(1, 2, 3), presets = listOf(Preset(1, "Tea", 2)),
            timers = s.timers.map { it.copy(name = "Tea") })
        assertEquals(full, Codec.decode(Codec.encode(full)))
        assertEquals(s, Codec.decode(Codec.encode(s)))
        assertEquals(State(), Codec.decode(Codec.encode(State())))
    }
    @Test fun `mixed sounds give each source the same chance and never repeat`() {
        val many = List(50) { "alarm$it" }
        val random = kotlin.random.Random(1)
        val first = List(2000) { Sounds.mixed(listOf(listOf("ringtone"), many), null, random).first() }
        assertEquals(1000.0, first.count { it == "ringtone" }.toDouble(), 100.0)
        repeat(200) { assertNotEquals("ringtone", Sounds.mixed(listOf(listOf("ringtone"), many), "ringtone", random).first()) }
        assertEquals(listOf("only"), Sounds.mixed(listOf(listOf("only"), emptyList()), "only", random))
        assertEquals(emptyList<String>(), Sounds.mixed(listOf(emptyList()), null, random))
    }
    @Test fun `the old library choice becomes its three parts`() {
        val a = Alarm(1, onceDay = 5)
        val old = Codec.encode(State(alarms = listOf(a))).replace("\"sounds\":[\"CHOSEN\"]", "\"sound\":\"RANDOM_ANY\"")
        assertEquals(setOf(SoundMode.RANDOM_ALARM, SoundMode.RANDOM_RINGTONE, SoundMode.RANDOM_SONG), Codec.decode(old).alarms.single().sounds)
    }
    @Test fun `alarms saved by version 0_1 still load`() {
        val old = """{"alarms":[{"id":5,"series":true,"start":1140,"end":1290,"gapMin":15,"gapMax":15,"max":13,"days":[5,6],"once":0,"label":"Test","on":true,"sound":"CHOSEN","vibrate":true,"fade":false,"snooze":5,"ring":5,"skip":0}],"paused":false,"snoozes":{},"timers":[],"sw":{"acc":0,"startE":0,"startW":0,"laps":[]},"cities":["Asia/Tokyo"],"armedAt":9,"armedIds":[5],"boot":3}"""
        val s = Codec.decode(old)
        assertEquals(Alarm(5, true, 1140, 1290, 15, 15, maxRings = 13, days = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY), label = "Test", fadeIn = false), s.alarms.single())
        assertEquals(Settings(), s.settings)
        // With both limits set, the one that used to end the series is kept, so it still rings as often.
        val counted = Codec.decode(old.replace("\"max\":13", "\"max\":4")).alarms.single()
        assertTrue(counted.byCount); assertEquals(4, Schedule.offsets(counted, 1).size)
    }
    @Test fun `quick alarm uses the next time the start comes round and is over after its last ring`() {
        val q = Quick(start = 420, gap = 10, rings = 3)
        val template = Alarm(0, vibrate = false, days = setOf(DayOfWeek.MONDAY))
        assertEquals(at(24, 7, 0), Schedule.next(Schedule.quick(q, template, 1, at(24, 6, 59), zone), at(24, 6, 59), zone))
        // Part way through today's times it waits for tomorrow instead of joining in.
        val a = Schedule.quick(q, template, 1, at(24, 7, 5), zone)
        assertEquals(listOf(at(25, 7, 0), at(25, 7, 10), at(25, 7, 20)), Schedule.runContaining(a, at(25, 7, 0), zone))
        assertFalse(a.vibrate)
        assertEquals(setOf(SoundMode.CHOSEN, SoundMode.PHONE_RINGTONE), a.sounds)
        assertFalse(Schedule.isOver(a, at(25, 7, 19), zone)); assertTrue(Schedule.isOver(a, at(25, 7, 20), zone))
        assertTrue(Schedule.isOver(Schedule.stopRest(a, at(25, 7, 0), zone), at(25, 7, 1), zone))
        assertFalse(Schedule.isOver(a.copy(temporary = false), at(26, 7, 0), zone))
        assertFalse(Schedule.quick(q.copy(rings = 1), template, 1, at(24, 7, 5), zone).series)
    }
    @Test fun `each alarm knows its own next ring, counting a snooze`() {
        val day = LocalDate.of(2026, 12, 25).toEpochDay()
        val early = Alarm(1, start = 420, onceDay = day); val late = Alarm(2, start = 480, onceDay = day)
        val s = State(alarms = listOf(early, late), snoozes = mapOf(2L to at(25, 6, 30)))
        assertEquals(listOf(at(25, 7, 0), at(25, 6, 30)), s.alarms.map { s.nextRing(it, at(25, 6, 0), zone) })
        assertEquals(at(25, 8, 0), s.nextRing(late, at(25, 6, 30), zone))
        assertNull(s.copy(paused = true).nextRing(early, at(25, 6, 0), zone))
        assertTrue(s.anyOn); assertFalse(s.copy(paused = true).anyOn)
        assertFalse(s.copy(alarms = s.alarms.map { it.copy(enabled = false) }).anyOn)
    }
    @Test fun `off for the day covers tomorrow too once it is past 6`() {
        assertEquals(at(25, 0, 0) - 1, Schedule.dayOffEnd(at(24, 5, 59), zone))
        assertEquals(at(26, 0, 0) - 1, Schedule.dayOffEnd(at(24, 6, 0), zone))
    }
    @Test fun `all off for a while rings again afterwards and ends by itself`() {
        val now = at(24, 12, 0); val until = Schedule.dayOffEnd(now, zone)
        val daily = Alarm(1, start = 420, days = DayOfWeek.entries.toSet())
        val later = Alarm(2, start = 420, dates = setOf(LocalDate.of(2026, 12, 30).toEpochDay()))
        val s = State(alarms = listOf(daily, later), snoozes = mapOf(1L to at(24, 12, 5))).allOff(until)
        assertFalse(s.anyOn); assertEquals(2, s.waiting.size)
        assertEquals(listOf(at(26, 7, 0), at(30, 7, 0)), s.alarms.map { s.nextRing(it, now, zone) })
        assertEquals(s, s.settled(until - 1))
        assertEquals(s.copy(paused = false, pausedUntil = 0), s.settled(until))
    }
    @Test fun `turning back on restores exactly the alarms that were on`() {
        val on = Alarm(1, start = 420, days = DayOfWeek.entries.toSet()); val off = on.copy(id = 2, enabled = false)
        val before = State(alarms = listOf(on, off))
        val s = before.allOff(0).settled(at(24, 12, 0))
        assertTrue(s.paused); assertNull(s.nextRing(on, at(24, 12, 0), zone)); assertEquals(listOf(on), s.waiting)
        assertEquals(before, s.allBack())
        assertFalse(State(alarms = listOf(off)).allOff(0).settled(1).paused) // nothing to bring back
    }
    @Test fun `an alarm added while all are off rings and the others still wait`() {
        val old = Alarm(1, start = 420, days = DayOfWeek.entries.toSet()); val new = old.copy(id = 2, start = 480)
        val s = State(alarms = listOf(old)).allOff(0).wake(setOf(2)).let { it.copy(alarms = it.alarms + new) }.settled(at(24, 12, 0))
        assertTrue(s.isOn(new)); assertFalse(s.isOn(old)); assertEquals(listOf(old), s.waiting)
        assertEquals(listOf(null, at(25, 8, 0)), s.alarms.map { s.nextRing(it, at(24, 12, 0), zone) })
        assertFalse(s.wake(setOf(1)).settled(at(24, 12, 0)).paused) // all switched on one by one
        assertEquals(setOf<Long>(), State().wake(setOf(1)).awake)
    }
    @Test fun `chosen dates ring on those days only and past ones are dropped`() {
        val days = setOf(24, 27, 30).map { LocalDate.of(2026, 12, it).toEpochDay() }.toSet()
        val a = Schedule.arm(Alarm(1, start = 420, dates = days), at(24, 12, 0), zone)
        assertEquals(2, a.dates.size)
        assertEquals(at(27, 7, 0), Schedule.next(a, at(24, 12, 0), zone))
        assertEquals(at(30, 7, 0), Schedule.next(a, at(27, 7, 0), zone))
        assertNull(Schedule.next(a, at(30, 7, 0), zone))
        val again = Schedule.arm(a, at(30, 8, 0), zone)
        assertTrue(again.dates.isEmpty())
        assertEquals(at(31, 7, 0), Schedule.next(again, at(30, 8, 0), zone))
    }
}
