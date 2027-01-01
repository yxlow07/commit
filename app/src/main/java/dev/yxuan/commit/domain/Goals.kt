package dev.yxuan.commit.domain

import dev.yxuan.commit.data.db.dao.GoalAggregate
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Where a repeating goal stands today. */
sealed interface GoalStatus {
    /** Still to do. [dueDay] is the last day to do it (Sunday, the month's last day, or the interval's day); [overdueDays] is above 0 only for INTERVAL goals. */
    data class Open(val dueDay: LocalDate, val overdueDays: Int = 0) : GoalStatus

    /** Done for now; it opens again on [nextDay] (Monday, the 1st, or the interval's day). */
    data class Done(val nextDay: LocalDate) : GoalStatus
}

/**
 * How far a TOTAL or BEST goal has got. [value] is the sum or the highest value; [achievedAt] is when an entry first
 * took it to the target (null without a target, or while it is below it).
 */
data class GoalProgress(val value: Double, val target: Double?, val achievedAt: Long?) {
    val achieved: Boolean get() = achievedAt != null
    val fraction: Float? get() = target?.takeIf { it > 0 }?.let { (value / it).coerceIn(0.0, 1.0).toFloat() }
}

/** What a group of goals adds up to: how many repeating goals are open, how many numeric ones reached their target. */
data class GoalSummary(val total: Int, val due: Int, val achieved: Int)

/**
 * Goal rules (pure). Repeating goals use calendar weeks (Monday to Sunday) and calendar months: a weekly goal done
 * on Wednesday is done until Monday, and due again (by the next Sunday) from then. An INTERVAL goal is due N days
 * after the day it was last done, and never done means due today.
 */
object Goals {
    fun status(goal: GoalEntity, lastDoneAt: Long?, today: LocalDate, zone: ZoneId): GoalStatus {
        require(goal.mode.repeats) { "Only repeating goals have a status" }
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

    /** Progress of a TOTAL (sum of amounts) or BEST (highest amount) goal from its entries, in any order. */
    fun progress(goal: GoalEntity, entries: List<GoalEntryEntity>): GoalProgress {
        val sorted = entries.filter { !it.deleted && it.amount != null }.sortedWith(compareBy({ it.doneAt }, { it.id }))
        val target = goal.target
        var running = 0.0
        var achievedAt: Long? = null
        for (e in sorted) {
            val amount = e.amount ?: continue
            running = if (goal.mode == GoalMode.BEST) maxOf(running, amount) else running + amount
            if (achievedAt == null && target != null && running >= target) achievedAt = e.doneAt
        }
        // A later edit or delete can take the value back under the target: then it is not achieved any more.
        if (target != null && running < target) achievedAt = null
        return GoalProgress(running, target, achievedAt)
    }

    /** The aggregate of a goal's entries (the same numbers the database query gives), for screens that already hold the entries. */
    fun aggregate(goalId: String, entries: List<GoalEntryEntity>): GoalAggregate {
        val live = entries.filter { !it.deleted }
        val amounts = live.mapNotNull { it.amount }
        return GoalAggregate(goalId, live.maxOfOrNull { it.doneAt }, amounts.takeIf { it.isNotEmpty() }?.sum(), amounts.maxOrNull(), live.size)
    }

    /** The sum (TOTAL) or highest value (BEST) of a numeric goal, from its aggregate. */
    fun value(goal: GoalEntity, aggregate: GoalAggregate?): Double =
        (if (goal.mode == GoalMode.BEST) aggregate?.best else aggregate?.total) ?: 0.0

    /** Counts for a set of goals, using the aggregates of their entries. */
    fun summarize(goals: List<GoalEntity>, aggregates: Map<String, GoalAggregate>, today: LocalDate, zone: ZoneId): GoalSummary {
        var due = 0
        var achieved = 0
        for (g in goals) {
            if (g.mode.repeats) {
                if (status(g, aggregates[g.id]?.lastDoneAt, today, zone) is GoalStatus.Open) due++
            } else {
                val target = g.target
                if (target != null && value(g, aggregates[g.id]) >= target) achieved++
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
