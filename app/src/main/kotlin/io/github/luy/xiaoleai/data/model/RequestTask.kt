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
    /** 失败原因或停止说明；成功时通常为空。 */
    val detail: String,
    /** 原始请求（截断保存），失败时可填回输入框重试。 */
    val prompt: String = "",
    /** 成功时最终输出的简短预览（首段，截断保存）。 */
    val resultPreview: String = "",
    /** 从发起到结束的耗时，未知时为 0。 */
    val durationMs: Long = 0,
    /** 实际执行任务的设备；旧记录没有这两个字段时保持为空。 */
    val executionDeviceId: String? = null,
    val executionDeviceName: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
