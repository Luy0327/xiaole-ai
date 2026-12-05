package ai.xiaole.app.agent.rootworker

/**
 * 双侧审计事件 + worker 有界环形缓冲（修正案 §4"可观测性"）。
 *
 * 事件只含关联 ID/操作类/身份指纹/时间/终态/原因码，**绝不含命令正文、密钥或用户数据**；
 * `fetchAuditRing` 只返回调用方自己的、有界的事件尾部，**无键枚举能力**（与被拒的
 * TASK_LIST 的判据：可枚举活动任务键）。
 */
internal class RootWorkerAudit(
    private val capacity: Int = 256,
) {
    data class Event(
        val ownerUid: Int,
        val androidUserId: Int,
        val sourceType: String,
        val sourceTaskId: String,
        val workerTaskId: String,
        val generation: Long,
        val operationName: String,
        val signerFingerprint: String,
        val timestampMs: Long,
        val state: RootWorkerTaskState?,
        val reasonCode: String,
    )

    private val ring = ArrayDeque<Event>()

    @Synchronized
    fun record(event: Event) {
        require(event.reasonCode.length <= 64) { "reasonCode too long" }
        ring.addLast(event)
        while (ring.size > capacity) ring.removeFirst()
    }

    /** 只返回指定身份的尾部事件（最多 maxEvents 条）；不支持按键枚举。 */
    @Synchronized
    fun tailFor(ownerUid: Int, androidUserId: Int, maxEvents: Int): List<Event> {
        val bounded = maxEvents.coerceIn(0, capacity)
        return ring.filter { it.ownerUid == ownerUid && it.androidUserId == androidUserId }
            .takeLast(bounded)
    }

    @Synchronized
    fun size(): Int = ring.size
}
