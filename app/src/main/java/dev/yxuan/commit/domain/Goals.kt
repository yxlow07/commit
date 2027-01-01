package dev.yxuan.commit.domain

import dev.yxuan.commit.data.db.dao.GoalAggregate
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.data.db.entity.GoalPeriod
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Where a tick goal (repeating or one-off) stands today. */
sealed interface GoalStatus {
    /** Still to do. [dueDay] is the last day to do it (Sunday, the month's last day, or the interval's day); [overdueDays] is above 0 only for INTERVAL goals. */
    data class Open(val dueDay: LocalDate, val overdueDays: Int = 0) : GoalStatus

    /** Done for now; it opens again on [nextDay] (Monday, the 1st, or the interval's day). */
    data class Done(val nextDay: LocalDate) : GoalStatus

    /** A one-off goal that is not done yet. It has no due day, so it sits under "No date" on the Agenda. */
    data object Undated : GoalStatus

    /** A one-off goal that was done on [day]. It stays finished. */
    data class Finished(val day: LocalDate) : GoalStatus
}

/**
 * How far a TOTAL or BEST goal has got. [value] is the sum or the highest value; [achievedAt] is when an entry first
 * took it to the target (null without a target, or while it is below it).
 */
data class GoalProgress(val value: Double, val target: Double?, val achievedAt: Long?, val lowerBetter: Boolean = false) {
    val achieved: Boolean get() = achievedAt != null

    /** How close to the target, 0 to 1. For lower-is-better goals it is target / value, so 27.5 against 25 reads 0.91. */
    val fraction: Float? get() = target?.takeIf { it > 0 }?.let {
        if (lowerBetter) (if (value > 0) (it / value).coerceIn(0.0, 1.0) else 0.0).toFloat()
        else (value / it).coerceIn(0.0, 1.0).toFloat()
    }
}

/** One finished week or month of a goal that resets: the period's first day and what was reached in it. [logged] is false when nothing was logged. */
data class PeriodResult(val start: LocalDate, val progress: GoalProgress, val logged: Boolean)

/** What a group of goals adds up to: how many tick goals are still open, how many numeric ones reached their target. */
data class GoalSummary(val total: Int, val due: Int, val achieved: Int)

/**
 * Goal rules (pure). Repeating goals use calendar weeks (Monday to Sunday) and calendar months: a weekly goal done
 * on Wednesday is done until Monday, and due again (by the next Sunday) from then. An INTERVAL goal is due N days
 * after the day it was last done, and never done means due today.
 */
object Goals {
    fun status(goal: GoalEntity, lastDoneAt: Long?, today: LocalDate, zone: ZoneId): GoalStatus {
        require(goal.mode.ticks) { "Only tick goals have a status" }
        val lastDone = lastDoneAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        return when (goal.mode) {
            GoalMode.WEEKLY -> {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                if (lastDone != null && !lastDone.isBefore(monday)) GoalStatus.Done(monday.plusWeeks(1))
                else GoalStatus.Open(monday.plusDays(6))
            }
            GoalMode.MONTHLY -> {
                val first = today.withDayOfMonth(1)
                if (lastDone != null && !lastDone.isBefore(first)) GoalStatus.Done(first.plusMonths(1))
                else GoalStatus.Open(today.with(TemporalAdjusters.lastDayOfMonth()))
            }
            GoalMode.ONCE -> if (lastDone != null) GoalStatus.Finished(lastDone) else GoalStatus.Undated
            else -> {
                val next = lastDone?.plusDays((goal.repeatDays ?: 1).coerceAtLeast(1).toLong())
                when {
                    next == null -> GoalStatus.Open(today)
                    next.isAfter(today) -> GoalStatus.Done(next)
                    else -> GoalStatus.Open(next, ChronoUnit.DAYS.between(next, today).toInt())
                }
            }
        }
    }

    /** The due day as a date-only due time (start of that day), so the Agenda can treat it like a todo's. */
    fun dueAt(open: GoalStatus.Open, zone: ZoneId): Long = open.dueDay.atStartOfDay(zone).toInstant().toEpochMilli()

    /** The first day (Monday, or the 1st) of the calendar week or month that contains [day]. */
    fun periodStart(period: GoalPeriod, day: LocalDate): LocalDate = when (period) {
        GoalPeriod.WEEKLY -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        GoalPeriod.MONTHLY -> day.withDayOfMonth(1)
    }

    /** The first day of the period after (or, with a negative [steps], before) the one starting on [start]. */
    fun periodShift(period: GoalPeriod, start: LocalDate, steps: Long = 1): LocalDate = when (period) {
        GoalPeriod.WEEKLY -> start.plusWeeks(steps)
        GoalPeriod.MONTHLY -> start.plusMonths(steps)
    }

    /**
     * Each finished period of a goal that resets, newest first, from the one before [today]'s back to the period of the
     * first entry (at most [limit]); periods with nothing logged are included, as misses. Empty for a goal that never resets.
     */
    fun pastPeriods(goal: GoalEntity, entries: List<GoalEntryEntity>, today: LocalDate, zone: ZoneId, limit: Int = 24): List<PeriodResult> {
        val period = goal.resets ?: return emptyList()
        val live = entries.filter { !it.deleted && it.amount != null }
        if (live.isEmpty()) return emptyList()
        val first = periodStart(period, Instant.ofEpochMilli(live.minOf { it.doneAt }).atZone(zone).toLocalDate())
        val out = mutableListOf<PeriodResult>()
        var start = periodShift(period, periodStart(period, today), -1)
        while (!start.isBefore(first) && out.size < limit) {
            val p = progress(goal, live, start, zone)
            out += PeriodResult(start, p, logged = live.any { periodStart(period, Instant.ofEpochMilli(it.doneAt).atZone(zone).toLocalDate()) == start })
            start = periodShift(period, start, -1)
        }
        return out
    }

    /**
     * Progress of a TOTAL (sum of amounts), BEST (highest amount) or LOWEST (lowest amount) goal from its entries, in
     * any order. A LOWEST goal reaches its target at or under it; the others at or over it. A goal that resets counts
     * only the entries of the calendar week or month that contains [today] (pass null to count them all).
     */
    fun progress(goal: GoalEntity, entries: List<GoalEntryEntity>, today: LocalDate? = null, zone: ZoneId = ZoneId.systemDefault()): GoalProgress {
        val period = goal.resets
        val window = if (period != null && today != null) periodStart(period, today).let { it to periodShift(period, it) } else null
        val inWindow = if (window == null) entries else entries.filter {
            val d = Instant.ofEpochMilli(it.doneAt).atZone(zone).toLocalDate()
            !d.isBefore(window.first) && d.isBefore(window.second)
        }
        val sorted = inWindow.filter { !it.deleted && it.amount != null }.sortedWith(compareBy({ it.doneAt }, { it.id }))
        val target = goal.target
        val lower = goal.mode == GoalMode.LOWEST
        fun reached(v: Double) = target != null && (if (lower) v <= target else v >= target)
        var running: Double? = null
        var achievedAt: Long? = null
        for (e in sorted) {
            val amount = e.amount ?: continue
            val current = running
            val next = when {
                current == null -> amount
                goal.mode == GoalMode.BEST -> maxOf(current, amount)
                lower -> minOf(current, amount)
                else -> current + amount
            }
            running = next
            if (achievedAt == null && reached(next)) achievedAt = e.doneAt
        }
        // A later edit or delete can take the value back off the target: then it is not achieved any more.
        if (running == null || !reached(running)) achievedAt = null
        return GoalProgress(running ?: 0.0, target, achievedAt, lower)
    }

    /** The aggregate of a goal's entries (the same numbers the database query gives), for screens that already hold the entries. */
    fun aggregate(goalId: String, entries: List<GoalEntryEntity>): GoalAggregate {
        val live = entries.filter { !it.deleted }
        val amounts = live.mapNotNull { it.amount }
        return GoalAggregate(goalId, live.maxOfOrNull { it.doneAt }, amounts.takeIf { it.isNotEmpty() }?.sum(), amounts.maxOrNull(), live.size, amounts.minOrNull())
    }

    /** The sum (TOTAL) or highest value (BEST) of a numeric goal, from its aggregate. */
    fun value(goal: GoalEntity, aggregate: GoalAggregate?): Double =
        when (goal.mode) {
            GoalMode.BEST -> aggregate?.best
            GoalMode.LOWEST -> aggregate?.lowest
            else -> aggregate?.total
        } ?: 0.0

    /** Counts for a set of goals, using the aggregates of their entries. */
    fun summarize(
        goals: List<GoalEntity>,
        aggregates: Map<String, GoalAggregate>,
        today: LocalDate,
        zone: ZoneId,
        /** Entries of the goals that reset, by goal: their value is the current period's, not the aggregate's. */
        entries: Map<String, List<GoalEntryEntity>> = emptyMap(),
    ): GoalSummary {
        var due = 0
        var achieved = 0
        for (g in goals) {
            if (g.mode.ticks) {
                val s = status(g, aggregates[g.id]?.lastDoneAt, today, zone)
                if (s is GoalStatus.Open || s is GoalStatus.Undated) due++
            } else if (g.resets != null) {
                if (progress(g, entries[g.id].orEmpty(), today, zone).achieved) achieved++
            } else {
                val target = g.target
                val agg = aggregates[g.id]
                val value = value(g, agg)
                // A lower-is-better goal needs an entry first: no entries is not "0, under the target".
                if (target != null && (if (g.mode == GoalMode.LOWEST) (agg?.entries ?: 0) > 0 && value <= target else value >= target)) achieved++
            }
        }
        return GoalSummary(goals.size, due, achieved)
    }

    /** 42.0 as "42", 42.5 as "42.5", 0.125 as "0.13": no trailing zeros. */
    fun amount(value: Double): String {
        val rounded = Math.round(value * 100) / 100.0
        return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString().trimEnd('0').trimEnd('.')
    }

    /** "42 reps", "42", or "42.5 kg". */
    fun withUnit(value: Double, unit: String?): String = if (unit.isNullOrBlank()) amount(value) else "${amount(value)} $unit"

    /** Parses what was typed in an amount field ("12", "12.5", "12,5"); null when it isn't a number. */
    fun parseAmount(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}
