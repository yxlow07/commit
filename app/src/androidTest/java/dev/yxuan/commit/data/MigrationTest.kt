package dev.yxuan.commit.data

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.yxuan.commit.data.db.AppDatabase
import dev.yxuan.commit.data.db.MIGRATION_10_11
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every schema version up to the current one migrates with user data intact (Room 3 helper). */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val file = instrumentation.targetContext.getDatabasePath("migration-test.db")

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, file, BundledSQLiteDriver(), AppDatabase::class)

    @Test
    fun migrate1To5KeepsData() = runTest {
        helper.createDatabase(1).use { v1 ->
            v1.execSQL(
                "INSERT INTO commitments (id, user_id, updated_at, deleted, dirty, name, type, color, sort_order, show_in_widget, archived) " +
                    "VALUES ('c1', NULL, 1, 0, 1, 'Study', 'standard', 0, 0, 1, 0)"
            )
            v1.execSQL(
                "INSERT INTO todos (id, user_id, updated_at, deleted, dirty, commitment_id, title, due_at, has_time, done_at, recur_interval_days, last_done_at) " +
                    "VALUES ('t1', NULL, 1, 0, 1, 'c1', 'Essay', NULL, 0, NULL, 3, 99)"
            )
            v1.execSQL(
                "INSERT INTO routines (id, user_id, updated_at, deleted, dirty, commitment_id, name, rest_between_exercises_s, sort_order) " +
                    "VALUES ('r1', NULL, 1, 0, 1, 'c1', 'Push Day', 120, 0)"
            )
        }
        helper.runMigrationsAndValidate(5).use { v5 ->
            assertEquals("Study", v5.single("SELECT name FROM commitments WHERE id = 'c1'"))
            assertEquals("Essay|3|99", v5.single("SELECT title || '|' || recur_interval_days || '|' || last_done_at FROM todos"))
            // v3 column added with its default; v2 table present; v4 dropped `dirty`, v5 re-added it
            // with default 1, so every existing row uploads on the first sync.
            assertEquals("0", v5.single("SELECT planned_days FROM routines"))
            assertEquals("0", v5.single("SELECT COUNT(*) FROM active_workout"))
            assertEquals("1", v5.single("SELECT dirty FROM todos"))
            for (table in listOf("commitments", "todos", "completions", "routines", "exercises", "workout_sessions", "workout_sets", "themes", "settings")) {
                assertTrue("$table has no dirty", v5.columns(table).contains("dirty"))
                assertTrue("$table lost updated_at", v5.columns(table).contains("updated_at"))
            }
        }
    }

    /** v10 → v11: a workout running during the update survives, now keyed by its session id and ready to sync. */
    @Test
    fun migrate10To11KeepsTheRunningWorkout() = runTest {
        helper.createDatabase(10).use { v10 ->
            v10.execSQL(
                "INSERT INTO active_workout (id, session_id, routine_id, exercise_index, set_no, phase, phase_started_at, phase_ends_at, reps, weight) " +
                    "VALUES (0, 's1', 'r1', 2, 3, 'rest', 1000, 61000, 8, 42.5)"
            )
        }
        helper.runMigrationsAndValidate(11, listOf(MIGRATION_10_11)).use { v11 ->
            assertEquals("s1|s1|r1|2|3|rest|61000|8|42.5|0|1", v11.single(
                "SELECT id || '|' || session_id || '|' || routine_id || '|' || exercise_index || '|' || set_no || '|' || phase || '|' || " +
                    "phase_ends_at || '|' || reps || '|' || weight || '|' || deleted || '|' || dirty FROM active_workout"
            ))
            assertTrue("updated_at is set so the row wins a sync", v11.single("SELECT updated_at FROM active_workout").toLong() > 0)
        }
    }

    /** v11 → v12: goals and their entries are new tables; what was there stays, and both tables can be written. */
    @Test
    fun migrate11To12AddsGoalsAndKeepsData() = runTest {
        helper.createDatabase(11).use { v11 ->
            v11.execSQL(
                "INSERT INTO commitments (id, user_id, updated_at, deleted, dirty, name, type, color, sort_order, show_in_widget, archived) " +
                    "VALUES ('c1', 'u', 1, 0, 0, 'Fitness', 'standard', 0, 0, 1, 0)"
            )
        }
        helper.runMigrationsAndValidate(12, emptyList()).use { v12 ->
            assertEquals("Fitness", v12.single("SELECT name FROM commitments WHERE id = 'c1'"))
            assertEquals("0", v12.single("SELECT COUNT(*) FROM goals"))
            assertEquals("0", v12.single("SELECT COUNT(*) FROM goal_entries"))
            v12.execSQL(
                "INSERT INTO goals (id, user_id, updated_at, deleted, dirty, commitment_id, title, description, mode, repeat_days, unit, target, sort_order) " +
                    "VALUES ('g1', 'u', 1, 0, 1, 'c1', 'Push-ups', '', 'total', NULL, 'reps', 100.5, 0)"
            )
            v12.execSQL(
                "INSERT INTO goal_entries (id, user_id, updated_at, deleted, dirty, goal_id, done_at, amount, remarks) " +
                    "VALUES ('e1', 'u', 1, 0, 1, 'g1', 1000, 20.0, 'easy')"
            )
            assertEquals("Push-ups|total|100.5|20.0|easy", v12.single(
                "SELECT g.title || '|' || g.mode || '|' || g.target || '|' || e.amount || '|' || e.remarks FROM goals g JOIN goal_entries e ON e.goal_id = g.id"
            ))
        }
    }

    private fun SQLiteConnection.single(sql: String): String = prepare(sql).use { st ->
        assertTrue("no row for $sql", st.step())
        st.getText(0)
    }

    private fun SQLiteConnection.columns(table: String): List<String> = prepare("PRAGMA table_info($table)").use { st ->
        buildList { while (st.step()) add(st.getText(1)) }
    }
}
