package ai.xiaole.app.ui.state

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * WP5 条目 58：DeviceTaskProjection 不变式——只存键、去重、活跃优先、不复制结果。
 */
class DeviceTaskProjectionTest {

    @Test fun snapshotMergesKeysActiveFirstAndDeduplicates() {
        val projection = DeviceTaskProjection(
            rootTaskKeys = {
                listOf(
                    DeviceTaskKey("root_task", "a"),
                    DeviceTaskKey("root_task", "b"),
                )
            },
            activeTaskKeys = {
                listOf(
                    DeviceTaskKey("terminal_session", "t1"),
                    DeviceTaskKey("root_task", "a"), // 与台账重复
                )
            },
        )
        assertEquals(
            listOf(
                DeviceTaskKey("terminal_session", "t1"),
                DeviceTaskKey("root_task", "a"),
                DeviceTaskKey("root_task", "b"),
            ),
            projection.snapshot(),
        )
    }

    @Test fun keysOfFiltersBySourceType() {
        val projection = DeviceTaskProjection(
            rootTaskKeys = {
                listOf(
                    DeviceTaskKey("root_task", "a"),
                    DeviceTaskKey("phone_tool", "p1"),
                )
            },
        )
        assertEquals(
            listOf(DeviceTaskKey("root_task", "a")),
            projection.keysOf("root_task"),
        )
    }

    @Test fun emptySourcesYieldEmptySnapshot() {
        assertEquals(emptyList<DeviceTaskKey>(), DeviceTaskProjection().snapshot())
    }
}
