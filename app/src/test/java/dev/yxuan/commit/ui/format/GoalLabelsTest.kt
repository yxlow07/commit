package dev.yxuan.commit.ui.format

import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.domain.GoalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class GoalLabelsTest {
    private val zone = ZoneId.of("UTC")
    private val locale = Locale.ENGLISH
    private val today = LocalDate.of(2026, 11, 18)

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun timelineSaysTodayAndYesterdayInWords() {
        assertEquals("Today, 12:25", GoalLabels.whenText(at(2026, 11, 18, 12, 25), today, zone, locale))
        assertEquals("Yesterday, 09:05", GoalLabels.whenText(at(2026, 11, 17, 9, 5), today, zone, locale))
    }

    @Test
    fun timelineShowsTheYearOnlyForOtherYears() {
        assertEquals("Fri 6 Nov, 18:02", GoalLabels.whenText(at(2026, 11, 6, 18, 2), today, zone, locale))
        assertEquals("Wed 31 Dec 2025, 23:59", GoalLabels.whenText(at(2025, 12, 31, 23, 59), today, zone, locale))
    }

    @Test
    fun entryAmountsReadAsAdditionsForTotalsAndValuesForBests() {
        assertEquals("+20 reps", GoalLabels.entry(GoalMode.TOTAL, 20.0, "reps"))
        assertEquals("100 kg", GoalLabels.entry(GoalMode.BEST, 100.0, "kg"))
        assertNull(GoalLabels.entry(GoalMode.WEEKLY, null, null))
    }

    @Test
    fun oneOffLabels() {
        val goal = GoalEntity(id = "g", updatedAt = 0, commitmentId = "c", title = "Meet Sam", mode = GoalMode.ONCE, sortOrder = 0)
        val today = LocalDate.of(2026, 11, 18)
        assertEquals("One-off", GoalLabels.repeat(goal))
        assertEquals("Not done yet", GoalLabels.status(goal, GoalStatus.Undated, today, Locale.UK))
        assertEquals("Done 5 Nov", GoalLabels.status(goal, GoalStatus.Finished(LocalDate.of(2026, 11, 5)), today, Locale.UK))
        assertEquals("Done 5 Jan 2026", GoalLabels.status(goal, GoalStatus.Finished(LocalDate.of(2026, 1, 5)), LocalDate.of(2027, 1, 1), Locale.UK))
    }
}
