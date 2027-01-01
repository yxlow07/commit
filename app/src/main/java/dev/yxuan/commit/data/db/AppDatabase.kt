package dev.yxuan.commit.data.db

import dev.yxuan.commit.data.db.dao.ListDao
import dev.yxuan.commit.data.db.entity.ListItemEntity
import dev.yxuan.commit.data.db.entity.GoalEntity
import dev.yxuan.commit.data.db.entity.GoalEntryEntity
import dev.yxuan.commit.data.db.dao.GoalDao
import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.DeleteColumn
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.migration.AutoMigrationSpec
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.yxuan.commit.data.db.dao.ActiveWorkoutDao
import dev.yxuan.commit.data.db.dao.CollectionDao
import dev.yxuan.commit.data.db.dao.CommitmentDao
import dev.yxuan.commit.data.db.dao.CompletionDao
import dev.yxuan.commit.data.db.dao.ExerciseDao
import dev.yxuan.commit.data.db.dao.RoutineDao
import dev.yxuan.commit.data.db.dao.SettingsDao
import dev.yxuan.commit.data.db.dao.ThemeDao
import dev.yxuan.commit.data.db.dao.TodoDao
import dev.yxuan.commit.data.db.dao.WorkoutSessionDao
import dev.yxuan.commit.data.db.dao.WorkoutSetDao
import dev.yxuan.commit.data.db.entity.ActiveWorkoutEntity
import dev.yxuan.commit.data.db.entity.CollectionGroupEntity
import dev.yxuan.commit.data.db.entity.CollectionItemEntity
import dev.yxuan.commit.data.db.entity.CommitmentEntity
import dev.yxuan.commit.data.db.entity.CompletionEntity
import dev.yxuan.commit.data.db.entity.ExerciseEntity
import dev.yxuan.commit.data.db.entity.RoutineEntity
import dev.yxuan.commit.data.db.entity.SettingsEntity
import dev.yxuan.commit.data.db.entity.ThemeEntity
import dev.yxuan.commit.data.db.entity.TodoEntity
import dev.yxuan.commit.data.db.entity.WorkoutSessionEntity
import dev.yxuan.commit.data.db.entity.WorkoutSetEntity
import kotlinx.coroutines.Dispatchers

@Database(
    entities = [
        CommitmentEntity::class,
        TodoEntity::class,
        CompletionEntity::class,
        RoutineEntity::class,
        ExerciseEntity::class,
        WorkoutSessionEntity::class,
        WorkoutSetEntity::class,
        ThemeEntity::class,
        SettingsEntity::class,
        ActiveWorkoutEntity::class,
        CollectionGroupEntity::class,
        CollectionItemEntity::class,
        ListItemEntity::class,
        GoalEntity::class,
        GoalEntryEntity::class,
    ],
    version = 13,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // M4: phone-only active_workout table
        AutoMigration(from = 2, to = 3), // M5: routines.planned_days
        AutoMigration(from = 3, to = 4, spec = DropDirtyColumns::class), // M7 (PowerSync, later removed)
        AutoMigration(from = 4, to = 5), // M7: hand-written sync, `dirty` back (default 1 = upload everything)
        AutoMigration(from = 5, to = 6), // M10: todos.recur_days, todos.reminder_lead_minutes
        AutoMigration(from = 6, to = 7), // Collections: collection_groups, collection_items
        AutoMigration(from = 7, to = 8), // todos.description
        AutoMigration(from = 8, to = 9), // Lists: list_items
        AutoMigration(from = 9, to = 10), // routines.icon
        AutoMigration(from = 11, to = 12), // Goals: goals, goal_entries
        AutoMigration(from = 12, to = 13), // goals.period: number goals that reset weekly or monthly
    ],
)
@ColumnTypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun commitmentDao(): CommitmentDao
    abstract fun todoDao(): TodoDao
    abstract fun completionDao(): CompletionDao
    abstract fun routineDao(): RoutineDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutSessionDao(): WorkoutSessionDao
    abstract fun workoutSetDao(): WorkoutSetDao
    abstract fun themeDao(): ThemeDao
    abstract fun settingsDao(): SettingsDao
    abstract fun activeWorkoutDao(): ActiveWorkoutDao
    abstract fun collectionDao(): CollectionDao
    abstract fun listDao(): ListDao
    abstract fun goalDao(): GoalDao

    companion object {
        const val FILE_NAME = "commit.db"

        /**
         * Opens the app database. Room 3 needs a [SQLiteDriver]; the bundled driver ships its own
         * SQLite, so behaviour (including JSON functions used by sync) is the same on every device.
         */
        fun build(context: Context, driver: SQLiteDriver = BundledSQLiteDriver()): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, FILE_NAME)
                .setDriver(driver)
                .addMigrations(MIGRATION_10_11)
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
    }
}

/** v3 → v4 dropped `dirty` for PowerSync; v5 re-adds it for the hand-written sync. */
@DeleteColumn(tableName = "commitments", columnName = "dirty")
@DeleteColumn(tableName = "todos", columnName = "dirty")
@DeleteColumn(tableName = "completions", columnName = "dirty")
@DeleteColumn(tableName = "routines", columnName = "dirty")
@DeleteColumn(tableName = "exercises", columnName = "dirty")
@DeleteColumn(tableName = "workout_sessions", columnName = "dirty")
@DeleteColumn(tableName = "workout_sets", columnName = "dirty")
@DeleteColumn(tableName = "themes", columnName = "dirty")
@DeleteColumn(tableName = "settings", columnName = "dirty")
class DropDirtyColumns : AutoMigrationSpec

/**
 * v10 → v11: the running workout becomes a synced row (id = session id, with `updated_at`, `deleted`, `dirty`),
 * shared with the watch. The table's key changes type, so it is rebuilt; a workout running during the update is kept.
 */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `active_workout_new` (`id` TEXT NOT NULL, `session_id` TEXT NOT NULL, `routine_id` TEXT NOT NULL, " +
                "`exercise_index` INTEGER NOT NULL, `set_no` INTEGER NOT NULL, `phase` TEXT NOT NULL, `phase_started_at` INTEGER NOT NULL, " +
                "`phase_ends_at` INTEGER, `reps` INTEGER NOT NULL, `weight` REAL NOT NULL, `updated_at` INTEGER NOT NULL DEFAULT 0, " +
                "`deleted` INTEGER NOT NULL DEFAULT 0, `dirty` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`id`))",
        )
        connection.execSQL(
            "INSERT INTO active_workout_new (id, session_id, routine_id, exercise_index, set_no, phase, phase_started_at, phase_ends_at, " +
                "reps, weight, updated_at, deleted, dirty) " +
                "SELECT session_id, session_id, routine_id, exercise_index, set_no, phase, phase_started_at, phase_ends_at, reps, weight, " +
                "CAST(strftime('%s', 'now') AS INTEGER) * 1000, 0, 1 FROM active_workout",
        )
        connection.execSQL("DROP TABLE active_workout")
        connection.execSQL("ALTER TABLE active_workout_new RENAME TO active_workout")
    }
}
