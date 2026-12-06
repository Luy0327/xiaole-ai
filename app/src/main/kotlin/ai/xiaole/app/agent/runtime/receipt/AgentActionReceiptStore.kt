package ai.xiaole.app.agent.runtime.receipt

import android.content.Context
import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** 一次已成功执行、需要留痕的动作。只保存摘要，不保存参数正文或密钥。 */
internal data class AgentActionReceipt(
    val id: String,
    val runId: String,
    val taskId: String,
    val decisionId: String?,
    val toolName: String,
    val domain: AutonomyDomain,
    val risk: ActionRisk,
    val reversible: Boolean,
    val target: String?,
    val summary: String,
    val createdAt: Long,
)

/**
 * 追加式本地回执。删除任务记录不删除回执；“再跑一次”前据此提示重复副作用。
 * 使用独立 JSONL 文件，不另建 Run/Task 状态库，也不需要 Room 迁移。
 */
internal object AgentActionReceiptStore {
    private const val FILE_NAME = "agent_action_receipts.jsonl"
    private const val MAX_LIST = 200
    private val lock = Any()

    fun record(context: Context, receipt: AgentActionReceipt) = record(receiptsFile(context), receipt)

    internal fun record(file: File, receipt: AgentActionReceipt) {
        synchronized(lock) {
            file.appendText(receipt.toJson().toString() + "\n")
        }
    }

    fun list(context: Context, taskId: String? = null, limit: Int = 20): List<AgentActionReceipt> =
        list(receiptsFile(context), taskId, limit)

    internal fun list(file: File, taskId: String? = null, limit: Int = 20): List<AgentActionReceipt> {
        synchronized(lock) {
            if (!file.exists()) return emptyList()
            return file.useLines { lines ->
                lines.mapNotNull { line ->
                    runCatching { JSONObject(line) }.getOrNull()?.toReceipt()
                }
                    .filter { taskId == null || it.taskId == taskId }
                    .toList()
                    .takeLast(limit.coerceIn(1, MAX_LIST))
                    .reversed()
            }
        }
    }

    fun newReceipt(
        runId: String,
        taskId: String,
        decisionId: String?,
        toolName: String,
        domain: AutonomyDomain,
        risk: ActionRisk,
        reversible: Boolean,
        target: String?,
        summary: String,
        createdAt: Long = System.currentTimeMillis(),
    ): AgentActionReceipt = AgentActionReceipt(
        id = UUID.randomUUID().toString(),
        runId = runId,
        taskId = taskId,
        decisionId = decisionId,
        toolName = toolName,
        domain = domain,
        risk = risk,
        reversible = reversible,
        target = target,
        summary = summary,
        createdAt = createdAt,
    )

    internal fun clearForTests(context: Context) {
        synchronized(lock) { receiptsFile(context).delete() }
    }

    private fun receiptsFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    private fun AgentActionReceipt.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("runId", runId)
        .put("taskId", taskId)
        .put("decisionId", decisionId ?: "")
        .put("toolName", toolName)
        .put("domain", domain.name)
        .put("risk", risk.name)
        .put("reversible", reversible)
        .put("target", target ?: "")
        .put("summary", summary)
        .put("createdAt", createdAt)

    private fun JSONObject.toReceipt(): AgentActionReceipt = AgentActionReceipt(
        id = optString("id"),
        runId = optString("runId"),
        taskId = optString("taskId"),
        decisionId = optString("decisionId").ifBlank { null },
        toolName = optString("toolName"),
        domain = runCatching { AutonomyDomain.valueOf(optString("domain")) }.getOrDefault(AutonomyDomain.LOCAL_FILES),
        risk = runCatching { ActionRisk.valueOf(optString("risk")) }.getOrDefault(ActionRisk.HIGH),
        reversible = optBoolean("reversible", false),
        target = optString("target").ifBlank { null },
        summary = optString("summary"),
        createdAt = optLong("createdAt"),
    )
}
