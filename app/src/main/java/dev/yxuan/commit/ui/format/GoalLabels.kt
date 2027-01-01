package dev.yxuan.commit.ui.format

import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalMode
import dev.yxuan.commit.domain.GoalProgress
import dev.yxuan.commit.domain.GoalStatus
import dev.yxuan.commit.domain.GoalSummary
import dev.yxuan.commit.domain.Goals
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Words for goals: how one repeats, where it stands, how far a number has got. */
object GoalLabels {
    private fun fmt(pattern: String, locale: Locale) = DateTimeFormatter.ofPattern(pattern, locale)

    /** "Once a week", "3 days after done", "Personal best". */
    fun repeat(goal: GoalEntity): String = when (goal.mode) {
        GoalMode.WEEKLY -> "Once a week"
        GoalMode.MONTHLY -> "Once a month"
        GoalMode.INTERVAL -> (goal.repeatDays ?: 1).let { if (it == 1) "The day after done" else "$it days after done" }
        GoalMode.TOTAL -> "Running total"
        GoalMode.BEST -> "Personal best"
    }

    /** "Due by Sunday", "Due today", "2 days overdue", "Done this week", "Next in 3 days". */
    fun status(goal: GoalEntity, status: GoalStatus, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (status) {
        is GoalStatus.Open -> when {
            status.overdueDays == 1 -> "1 day overdue"
            status.overdueDays > 1 -> "${status.overdueDays} days overdue"
            status.dueDay == today -> "Due today"
            goal.mode == GoalMode.WEEKLY -> "Due by " + status.dueDay.format(fmt("EEEE", locale))
            else -> "Due by " + status.dueDay.format(fmt("d MMM", locale))
        }
        is GoalStatus.Done -> when (goal.mode) {
            GoalMode.WEEKLY -> "Done this week"
            GoalMode.MONTHLY -> "Done this month"
            else -> when (val days = ChronoUnit.DAYS.between(today, status.nextDay)) {
                1L -> "Next tomorrow"
                else -> "Next in $days days"
            }
        }
    }

    /** "42 / 100 reps", or "42 reps" without a target. */
    fun progress(goal: GoalEntity, progress: GoalProgress): String {
        val target = progress.target
        return if (target == null) Goals.withUnit(progress.value, goal.unit)
        else "${Goals.amount(progress.value)} / ${Goals.withUnit(target, goal.unit)}"
    }

    fun achieved(achievedAt: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String =
        "Achieved " + Instant.ofEpochMilli(achievedAt).atZone(zone).toLocalDate().format(fmt("d MMM", locale))

    /** What an entry was: "+20 reps" for a total, "100 kg" for a best, null for a tick. */
    fun entry(mode: GoalMode, amount: Double?, unit: String?): String? = when {
        amount == null -> null
        mode == GoalMode.TOTAL -> "+" + Goals.withUnit(amount, unit)
        else -> Goals.withUnit(amount, unit)
    }

    /** When an entry happened, for the timeline: "Today, 12:25", "Yesterday, 09:10", "Thu 20 Nov, 18:02". */
    fun whenText(at: Long, today: LocalDate, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val time = Instant.ofEpochMilli(at).atZone(zone)
        val day = time.toLocalDate()
        val label = when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> day.format(fmt(if (day.year == today.year) "EEE d MMM" else "EEE d MMM yyyy", locale))
        }
        return label + ", " + time.format(fmt("HH:mm", locale))
    }

    /** The Groups row and screen subtitle: "2 due, 1 achieved". */
    fun summary(s: GoalSummary): String = when {
        s.total == 0 -> "Nothing here yet"
        else -> listOfNotNull(
            if (s.due > 0) "${s.due} due" else null,
            if (s.achieved > 0) "${s.achieved} achieved" else null,
        ).joinToString(", ").ifEmpty { "Up to date" }
    }
}
