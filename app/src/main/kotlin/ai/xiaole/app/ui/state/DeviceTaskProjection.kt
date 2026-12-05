package ai.xiaole.app.ui.state

/**
 * 只读统一任务投影（WP5 条目 58）——**只存 `(sourceType, sourceTaskId)` 键**。
 *
 * 不变式（设计"任务数据流唯一分工"）：
 * - 历史来自既有持久化结果（终端/安装 supervisor 的结果存储、root 提交台账），投影不复制结果正文；
 * - 身份部分由查询隐式解析，投影不复制身份；
 * - 第二份状态源禁止：本类只是键的只读汇聚视图，状态查询一律回源（各 registry/store）。
 */
internal class DeviceTaskProjection(
    /** root worker 任务键来源（提交台账——只取键与对账元数据）。 */
    private val rootTaskKeys: () -> List<DeviceTaskKey> = { emptyList() },
    /** 运行中任务键来源（RuntimeRunRegistry 等活跃源）。 */
    private val activeTaskKeys: () -> List<DeviceTaskKey> = { emptyList() },
) {
    /** 汇聚快照（键去重、稳定顺序：活跃优先，其后按插入序）。 */
    fun snapshot(): List<DeviceTaskKey> {
        val seen = LinkedHashSet<DeviceTaskKey>()
        seen += activeTaskKeys()
        seen += rootTaskKeys()
        return seen.toList()
    }

    /** 按源类型过滤（详情/报告路由用）。 */
    fun keysOf(sourceType: String): List<DeviceTaskKey> =
        snapshot().filter { it.sourceType == sourceType }
}

/** 任务统一键（路由参数与投影共用形状）。 */
internal data class DeviceTaskKey(
    val sourceType: String,
    val sourceTaskId: String,
)
