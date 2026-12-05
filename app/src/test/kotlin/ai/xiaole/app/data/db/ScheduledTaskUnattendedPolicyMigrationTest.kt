package ai.xiaole.app.data.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import ai.xiaole.app.data.model.ScheduledTaskUnattendedPolicy
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * MIGRATION_31_32：scheduled_tasks 新增 unattended_policy 列（design_draft §5.2 / §7.4 P36）。
 * 旧记录（无该列）迁移后必须等价于 WAIT_AND_REMIND。
 *
 * 注：本类依赖 Robolectric + SQLite native，宿主沙箱环境因
 * UnsatisfiedLinkError（DefaultNativeRuntimeLoader / SQLiteConnection）无法运行，
 * 属环境性失败，由 proot 门验证。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduledTaskUnattendedPolicyMigrationTest {

    @Test
    fun migration31To32DefaultsLegacyRowsToWaitAndRemind() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "unattended-policy-${UUID.randomUUID()}.db"
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(31) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            VERSION_31_SCHEDULED_TASKS_SCHEMA.forEach(db::execSQL)
                            db.execSQL(
                                "INSERT INTO scheduled_tasks (" +
                                    "id, name, prompt, enabled, trigger_kind, schedule_json, " +
                                    "misfire_policy, misfire_window_minutes, quiet_hours_json, " +
                                    "delivery_mode, show_running_notification, session_mode, " +
                                    "dedicated_conversation_key, model_id, reasoning_effort, " +
                                    "capabilities_json, timeout_seconds, memo, memo_updated_at, " +
                                    "next_run_at, last_run_at, last_status, last_summary, " +
                                    "consecutive_failures, auto_disabled_reason, created_at, updated_at) VALUES (" +
                                    "'task-1', '早报', '总结昨日新闻', 1, 'daily', " +
                                    "'{\"kind\":\"daily\",\"hour\":9,\"minute\":0}', " +
                                    "'run_once_within_window', 180, " +
                                    "'{\"enabled\":false,\"startHour\":23,\"startMinute\":0,\"endHour\":7,\"endMinute\":30}', " +
                                    "'always', 0, 'isolated', NULL, NULL, NULL, " +
                                    "'{\"browserTools\":true,\"deviceReadTools\":true,\"deviceActionTools\":false," +
                                    "\"terminalTools\":true,\"mcpTools\":true,\"guiTools\":false}', " +
                                    "300, '', 0, NULL, NULL, NULL, '', 0, NULL, 1, 1)",
                            )
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build(),
        )
        try {
            helper.writableDatabase.use { db ->
                XiaoleDatabase.MIGRATION_31_32.migrate(db)

                db.query("SELECT unattended_policy FROM scheduled_tasks WHERE id = 'task-1'").use { cursor ->
                    check(cursor.moveToFirst())
                    val persisted = cursor.getString(0)
                    assertEquals("wait_and_remind", persisted)
                    assertEquals(
                        ScheduledTaskUnattendedPolicy.WAIT_AND_REMIND,
                        ScheduledTaskUnattendedPolicy.fromPersistedValue(persisted),
                    )
                }

                db.execSQL(
                    "INSERT INTO scheduled_tasks (" +
                        "unattended_policy, id, name, prompt, enabled, trigger_kind, schedule_json, " +
                        "misfire_policy, misfire_window_minutes, quiet_hours_json, " +
                        "delivery_mode, show_running_notification, session_mode, " +
                        "dedicated_conversation_key, model_id, reasoning_effort, " +
                        "capabilities_json, timeout_seconds, memo, memo_updated_at, " +
                        "next_run_at, last_run_at, last_status, last_summary, " +
                        "consecutive_failures, auto_disabled_reason, created_at, updated_at) VALUES (" +
                        "'skip_occurrence', 'task-2', '巡检', '检查构建状态', 1, 'daily', " +
                        "'{\"kind\":\"daily\",\"hour\":9,\"minute\":0}', " +
                        "'run_once_within_window', 180, " +
                        "'{\"enabled\":false,\"startHour\":23,\"startMinute\":0,\"endHour\":7,\"endMinute\":30}', " +
                        "'always', 0, 'isolated', NULL, NULL, NULL, " +
                        "'{\"browserTools\":true,\"deviceReadTools\":true,\"deviceActionTools\":false," +
                        "\"terminalTools\":true,\"mcpTools\":true,\"guiTools\":false}', " +
                        "300, '', 0, NULL, NULL, NULL, '', 0, NULL, 1, 1)",
                )
                db.query("SELECT unattended_policy FROM scheduled_tasks WHERE id = 'task-2'").use { cursor ->
                    check(cursor.moveToFirst())
                    assertEquals("skip_occurrence", cursor.getString(0))
                }
            }
        } finally {
            helper.close()
            context.deleteDatabase(databaseName)
        }
    }

    private companion object {
        val VERSION_31_SCHEDULED_TASKS_SCHEMA = listOf(
            "CREATE TABLE scheduled_tasks (id TEXT NOT NULL PRIMARY KEY, " +
                "name TEXT NOT NULL, prompt TEXT NOT NULL, enabled INTEGER NOT NULL, " +
                "trigger_kind TEXT NOT NULL, schedule_json TEXT NOT NULL, " +
                "misfire_policy TEXT NOT NULL, misfire_window_minutes INTEGER NOT NULL, " +
                "quiet_hours_json TEXT NOT NULL, delivery_mode TEXT NOT NULL, " +
                "show_running_notification INTEGER NOT NULL DEFAULT 0, session_mode TEXT NOT NULL, " +
                "dedicated_conversation_key TEXT, model_id TEXT, reasoning_effort TEXT, " +
                "capabilities_json TEXT NOT NULL, timeout_seconds INTEGER NOT NULL, " +
                "memo TEXT NOT NULL, memo_updated_at INTEGER NOT NULL, " +
                "next_run_at INTEGER, last_run_at INTEGER, last_status TEXT, " +
                "last_summary TEXT NOT NULL, consecutive_failures INTEGER NOT NULL, " +
                "auto_disabled_reason TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS index_scheduled_tasks_enabled_next_run_at " +
                "ON scheduled_tasks (enabled, next_run_at)",
        )
    }
}
