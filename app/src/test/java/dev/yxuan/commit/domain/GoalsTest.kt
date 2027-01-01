package dev.yxuan.commit.domain

import dev.yxuan.commit.data.db.dao.GoalAggregate
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class GoalsTest {
    private val zone = ZoneId.of("Europe/London")

    private fun goal(mode: GoalMode, days: Int? = null, target: Double? = null) =
        GoalEntity(id = "g", updatedAt = 0, commitmentId = "c", title = "Goal", mode = mode, repeatDays = days, target = target, sortOrder = 0)

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    private fun entry(id: String, doneAt: Long, amount: Double?, deleted: Boolean = false) =
        GoalEntryEntity(id = id, updatedAt = 0, goalId = "g", doneAt = doneAt, amount = amount, deleted = deleted)

    private fun saving() = goal(GoalMode.TOTAL, target = 300.0).copy(period = "monthly")

    @Test
    fun aMonthlyTotalCountsOnlyThisMonth() {
        val e = listOf(entry("a", at(2026, 10, 20), 120.0), entry("b", at(2026, 11, 3), 100.0), entry("c", at(2026, 11, 17), 50.0))
        val p = Goals.progress(saving(), e, day(2026, 11, 18), zone)
        assertEquals(150.0, p.value, 0.0)
        assertNull(p.achievedAt)
        assertEquals(0.5f, p.fraction!!, 0f)
        assertEquals(120.0, Goals.progress(saving(), e, day(2026, 10, 25), zone).value, 0.0)
    }

    @Test
    fun aMonthlyGoalIsReachedWithinTheMonthAndStartsAgainNextMonth() {
        val e = listOf(entry("a", at(2026, 10, 2), 200.0), entry("b", at(2026, 10, 28), 150.0))
        assertEquals(at(2026, 10, 28), Goals.progress(saving(), e, day(2026, 10, 30), zone).achievedAt)
        val nov = Goals.progress(saving(), e, day(2026, 11, 1), zone)
        assertEquals(0.0, nov.value, 0.0)
        assertNull(nov.achievedAt)
    }

    @Test
    fun pastMonthsListEveryMonthSinceTheFirstEntryIncludingMisses() {
        val e = listOf(entry("a", at(2026, 9, 10), 320.0), entry("c", at(2026, 11, 3), 100.0))
        val past = Goals.pastPeriods(saving(), e, day(2026, 11, 18), zone)
        assertEquals(listOf(day(2026, 10, 1), day(2026, 9, 1)), past.map { it.start })
        assertFalse(past[0].logged)
        assertFalse(past[0].progress.achieved)
        assertTrue(past[1].logged)
        assertTrue(past[1].progress.achieved)
        assertEquals(320.0, past[1].progress.value, 0.0)
    }

    @Test
    fun weeklyPeriodsRunMondayToSunday() {
        assertEquals(day(2026, 11, 16), Goals.periodStart(dev.yxuan.commit.data.db.entity.GoalPeriod.WEEKLY, day(2026, 11, 22)))
        assertEquals(day(2026, 11, 23), Goals.periodStart(dev.yxuan.commit.data.db.entity.GoalPeriod.WEEKLY, day(2026, 11, 23)))
        assertEquals(day(2026, 11, 1), Goals.periodStart(dev.yxuan.commit.data.db.entity.GoalPeriod.MONTHLY, day(2026, 11, 30)))
    }

    @Test
    fun theSummaryUsesTheCurrentPeriodNotTheAllTimeTotal() {
        val lastMonth = listOf(entry("a", at(2026, 10, 10), 500.0))
        val allTime = GoalAggregate("g", at(2026, 10, 10), 500.0, 500.0, 1, 500.0)
        assertEquals(0, Goals.summarize(listOf(saving()), mapOf("g" to allTime), day(2026, 11, 18), zone, mapOf("g" to lastMonth)).achieved)
        val thisMonth = lastMonth + entry("b", at(2026, 11, 2), 300.0)
        assertEquals(1, Goals.summarize(listOf(saving()), mapOf("g" to allTime), day(2026, 11, 18), zone, mapOf("g" to thisMonth)).achieved)
    }

    @Test
    fun onlyNumberGoalsReset() {
        assertNull(goal(GoalMode.WEEKLY).copy(period = "monthly").resets)
        assertNull(goal(GoalMode.TOTAL).resets)
    }

    private fun lowest(target: Double? = 25.0) = goal(GoalMode.LOWEST, target = target)

    @Test
    fun lowestKeepsTheLowestValueAndReachesTheTargetAtOrUnderIt() {
        val p = Goals.progress(lowest(), listOf(entry("a", at(2026, 11, 1), 31.0), entry("b", at(2026, 11, 8), 27.0), entry("c", at(2026, 11, 15), 24.5), entry("d", at(2026, 11, 22), 26.0)))
        assertEquals(24.5, p.value, 0.0)
        assertEquals(at(2026, 11, 15), p.achievedAt)
        assertEquals(1f, p.fraction!!, 0f)
    }

    @Test
    fun lowestAboveTheTargetIsNotAchievedAndShowsHowClose() {
        val p = Goals.progress(lowest(), listOf(entry("a", at(2026, 11, 1), 31.0), entry("b", at(2026, 11, 8), 27.5)))
        assertEquals(27.5, p.value, 0.0)
        assertNull(p.achievedAt)
        assertEquals(25f / 27.5f, p.fraction!!, 0.0001f)
    }

    @Test
    fun lowestIsNotAchievedAnyMoreWhenTheBestEntryIsDeleted() {
        val p = Goals.progress(lowest(), listOf(entry("a", at(2026, 11, 1), 27.0), entry("c", at(2026, 11, 15), 24.0, deleted = true)))
        assertEquals(27.0, p.value, 0.0)
        assertNull(p.achievedAt)
    }

    @Test
    fun lowestWithNoEntriesIsNotAchievedInTheSummary() {
        assertEquals(0, Goals.summarize(listOf(lowest()), emptyMap(), day(2026, 11, 18), zone).achieved)
        val withEntry = GoalAggregate("g", at(2026, 11, 15), null, 24.0, 1, 24.0)
        assertEquals(1, Goals.summarize(listOf(lowest()), mapOf("g" to withEntry), day(2026, 11, 18), zone).achieved)
    }

    @Test
    fun oneOffNotDoneHasNoDueDay() {
        assertEquals(GoalStatus.Undated, Goals.status(goal(GoalMode.ONCE), null, day(2026, 11, 18), zone))
    }

    @Test
    fun oneOffStaysFinishedForever() {
        val done = at(2026, 1, 5)
        assertEquals(GoalStatus.Finished(day(2026, 1, 5)), Goals.status(goal(GoalMode.ONCE), done, day(2026, 1, 5), zone))
        assertEquals(GoalStatus.Finished(day(2026, 1, 5)), Goals.status(goal(GoalMode.ONCE), done, day(2027, 6, 1), zone))
    }

    @Test
    fun summaryCountsAnOpenOneOffAsDue() {
        val goals = listOf(goal(GoalMode.ONCE).copy(id = "a"), goal(GoalMode.ONCE).copy(id = "b"))
        val done = GoalAggregate("b", at(2026, 11, 10), null, null, 1)
        val s = Goals.summarize(goals, mapOf("b" to done), day(2026, 11, 18), zone)
        assertEquals(2, s.total)
        assertEquals(1, s.due)
    }

    // Monday 16 Nov 2026 to Sunday 22 Nov 2026.
    @Test
    fun weeklyNeverDoneIsDueBySunday() {
        assertEquals(GoalStatus.Open(day(2026, 11, 22)), Goals.status(goal(GoalMode.WEEKLY), null, day(2026, 11, 18), zone))
    }

    @Test
    fun weeklyDoneThisWeekOpensAgainOnMonday() {
        val done = at(2026, 11, 17)
        assertEquals(GoalStatus.Done(day(2026, 11, 23)), Goals.status(goal(GoalMode.WEEKLY), done, day(2026, 11, 22), zone))
    }

    @Test
    fun weeklyDoneLastSundayIsOpenOnMonday() {
        val lastSunday = at(2026, 11, 15, 23)
        assertEquals(GoalStatus.Open(day(2026, 11, 22)), Goals.status(goal(GoalMode.WEEKLY), lastSunday, day(2026, 11, 16), zone))
    }

    @Test
    fun weeklyDoneOnMondayCountsForThatWeek() {
        val monday = at(2026, 11, 16, 0)
        assertTrue(Goals.status(goal(GoalMode.WEEKLY), monday, day(2026, 11, 20), zone) is GoalStatus.Done)
    }

    @Test
    fun weeklyIsNeverOverdue() {
        val old = at(2026, 9, 1)
        assertEquals(0, (Goals.status(goal(GoalMode.WEEKLY), old, day(2026, 11, 20), zone) as GoalStatus.Open).overdueDays)
    }

    @Test
    fun monthlyUsesTheCalendarMonth() {
        val g = goal(GoalMode.MONTHLY)
        assertEquals(GoalStatus.Open(day(2026, 11, 30)), Goals.status(g, null, day(2026, 11, 3), zone))
        assertEquals(GoalStatus.Done(day(2026, 12, 1)), Goals.status(g, at(2026, 11, 2), day(2026, 11, 30), zone))
        assertEquals(GoalStatus.Open(day(2026, 12, 31)), Goals.status(g, at(2026, 11, 30), day(2026, 12, 1), zone))
    }

    @Test
    fun monthlyLastDayHandlesShortMonthsAndLeapYears() {
        val g = goal(GoalMode.MONTHLY)
        assertEquals(GoalStatus.Open(day(2027, 2, 28)), Goals.status(g, null, day(2027, 2, 10), zone))
        assertEquals(GoalStatus.Open(day(2028, 2, 29)), Goals.status(g, null, day(2028, 2, 10), zone))
    }

    @Test
    fun monthlyAcrossTheYearEnd() {
        val g = goal(GoalMode.MONTHLY)
        assertEquals(GoalStatus.Done(day(2027, 1, 1)), Goals.status(g, at(2026, 12, 5), day(2026, 12, 31), zone))
        assertEquals(GoalStatus.Open(day(2027, 1, 31)), Goals.status(g, at(2026, 12, 5), day(2027, 1, 1), zone))
    }

    @Test
    fun intervalNeverDoneIsDueToday() {
        assertEquals(GoalStatus.Open(day(2026, 11, 18)), Goals.status(goal(GoalMode.INTERVAL, 3), null, day(2026, 11, 18), zone))
    }

    @Test
    fun intervalCountsDaysAfterTheLastEntry() {
        val g = goal(GoalMode.INTERVAL, 3)
        val done = at(2026, 11, 10, 23)
        assertEquals(GoalStatus.Done(day(2026, 11, 13)), Goals.status(g, done, day(2026, 11, 12), zone))
        assertEquals(GoalStatus.Open(day(2026, 11, 13), 0), Goals.status(g, done, day(2026, 11, 13), zone))
        assertEquals(GoalStatus.Open(day(2026, 11, 13), 2), Goals.status(g, done, day(2026, 11, 15), zone))
    }

    @Test
    fun intervalOfOneDayIsDueTheNextDay() {
        val g = goal(GoalMode.INTERVAL, 1)
        assertTrue(Goals.status(g, at(2026, 11, 10), day(2026, 11, 10), zone) is GoalStatus.Done)
        assertEquals(GoalStatus.Open(day(2026, 11, 11), 0), Goals.status(g, at(2026, 11, 10), day(2026, 11, 11), zone))
    }

    @Test
    fun dueAtIsTheStartOfTheDueDay() {
        assertEquals(at(2026, 11, 22, 0), Goals.dueAt(GoalStatus.Open(day(2026, 11, 22)), zone))
    }

    @Test
    fun totalAddsAmountsAndFindsTheDayTheTargetWasReached() {
        val g = goal(GoalMode.TOTAL, target = 100.0)
        val entries = listOf(entry("b", at(2026, 11, 2), 40.0), entry("a", at(2026, 11, 1), 30.0), entry("c", at(2026, 11, 3), 35.0))
        val p = Goals.progress(g, entries)
        assertEquals(105.0, p.value, 0.0)
        assertEquals(at(2026, 11, 3), p.achievedAt)
        assertTrue(p.achieved)
        assertEquals(1f, p.fraction!!, 0f)
    }

    @Test
    fun totalBelowTheTargetIsNotAchieved() {
        val p = Goals.progress(goal(GoalMode.TOTAL, target = 100.0), listOf(entry("a", at(2026, 11, 1), 25.0)))
        assertFalse(p.achieved)
        assertEquals(0.25f, p.fraction!!, 0f)
    }

    @Test
    fun totalWithDecimalsAndNoTarget() {
        val p = Goals.progress(goal(GoalMode.TOTAL), listOf(entry("a", 1, 0.1), entry("b", 2, 0.2)))
        assertEquals(0.3, p.value, 1e-9)
        assertNull(p.fraction)
        assertNull(p.achievedAt)
    }

    @Test
    fun bestKeepsTheHighestValueNotTheLatest() {
        val g = goal(GoalMode.BEST, target = 100.0)
        val entries = listOf(entry("a", at(2026, 11, 1), 90.0), entry("b", at(2026, 11, 8), 102.5), entry("c", at(2026, 11, 15), 95.0))
        val p = Goals.progress(g, entries)
        assertEquals(102.5, p.value, 0.0)
        assertEquals(at(2026, 11, 8), p.achievedAt)
    }

    @Test
    fun deletedEntriesAreIgnoredAndCanUnachieve() {
        val g = goal(GoalMode.TOTAL, target = 50.0)
        val entries = listOf(entry("a", 1, 30.0), entry("b", 2, 30.0, deleted = true))
        val p = Goals.progress(g, entries)
        assertEquals(30.0, p.value, 0.0)
        assertFalse(p.achieved)
    }

    @Test
    fun noEntriesIsZero() {
        val p = Goals.progress(goal(GoalMode.BEST, target = 10.0), emptyList())
        assertEquals(0.0, p.value, 0.0)
        assertFalse(p.achieved)
    }

    @Test
    fun summaryCountsDueRepeatingGoalsAndAchievedNumericOnes() {
        val today = day(2026, 11, 18)
        val weeklyDone = goal(GoalMode.WEEKLY).copy(id = "w1")
        val weeklyOpen = goal(GoalMode.WEEKLY).copy(id = "w2")
        val total = goal(GoalMode.TOTAL, target = 100.0).copy(id = "t1")
        val best = goal(GoalMode.BEST, target = 100.0).copy(id = "b1")
        val noTarget = goal(GoalMode.TOTAL).copy(id = "t2")
        val aggregates = mapOf(
            "w1" to GoalAggregate("w1", at(2026, 11, 17), null, null, 1),
            "t1" to GoalAggregate("t1", 5, 120.0, 40.0, 3),
            "b1" to GoalAggregate("b1", 5, 150.0, 90.0, 2),
            "t2" to GoalAggregate("t2", 5, 999.0, 999.0, 1),
        )
        val s = Goals.summarize(listOf(weeklyDone, weeklyOpen, total, best, noTarget), aggregates, today, zone)
        assertEquals(GoalSummary(total = 5, due = 1, achieved = 1), s)
    }

    @Test
    fun valueUsesTheSumForTotalAndTheHighestForBest() {
        val agg = GoalAggregate("g", 1, 150.0, 90.0, 2)
        assertEquals(150.0, Goals.value(goal(GoalMode.TOTAL), agg), 0.0)
        assertEquals(90.0, Goals.value(goal(GoalMode.BEST), agg), 0.0)
        assertEquals(0.0, Goals.value(goal(GoalMode.BEST), null), 0.0)
    }

    @Test
    fun amountsAreFormattedWithoutTrailingZeros() {
        assertEquals("42", Goals.amount(42.0))
        assertEquals("42.5", Goals.amount(42.5))
        assertEquals("0.13", Goals.amount(0.125))
        assertEquals("100 kg", Goals.withUnit(100.0, "kg"))
        assertEquals("7", Goals.withUnit(7.0, null))
        assertEquals("7", Goals.withUnit(7.0, " "))
    }

    @Test
    fun typedAmountsAcceptACommaAndRejectGarbage() {
        assertEquals(12.5, Goals.parseAmount("12,5")!!, 0.0)
        assertEquals(12.0, Goals.parseAmount(" 12 ")!!, 0.0)
        assertNull(Goals.parseAmount(""))
        assertNull(Goals.parseAmount("abc"))
        assertNull(Goals.parseAmount("NaN"))
    }
}
