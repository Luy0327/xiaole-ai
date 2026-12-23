package io.github.luy.xiaoleai.data.model

import kotlinx.serialization.Serializable

/** 一次性请求的任务状态。 */
internal enum class RequestTaskStatus(val wire: String) {
    RUNNING("running"),
    DONE("done"),
    FAILED("failed"),
    STOPPED("stopped");

    companion object {
        fun fromWire(value: String?): RequestTaskStatus? = entries.firstOrNull { it.wire == value }
    }
}

/** 普通对话请求的任务记录：任务标识就是运行标识，跨重启保留用于「任务」页的历史。 */
@Serializable
internal data class RequestTaskRecord(
    val id: String,
    val conversationId: String,
    val title: String,
    val status: RequestTaskStatus,
    val detail: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
