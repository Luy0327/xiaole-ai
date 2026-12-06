package ai.xiaole.app.agent.model

/**
 * 上下文压力提示：只在跨越档位时各发一次，明确告诉模型下一步该做什么，
 * 而不是让它在接近压缩阈值时才开始节省读取。
 */
internal class ContextPressureNotifier {
    private var level = 0

    fun onTokens(tokens: Int?, window: Int?): String? {
        if (tokens == null || window == null || window <= 0 || tokens < 0) return null
        val ratio = tokens.toDouble() / window
        val before = level
        while (level < THRESHOLDS.size && ratio >= THRESHOLDS[level]) level++
        return if (level > before) MESSAGES[level - 1] else null
    }

    private companion object {
        val THRESHOLDS = doubleArrayOf(0.65, 0.80, 0.92)
        val MESSAGES = listOf(
            "[上下文提示] 已使用约 65%：较早的工具输出会先被折叠。优先读取必要内容，尽快把关键结论写入答复。",
            "[上下文提示] 已使用约 80%：接近摘要阈值。避免重复读取同一文件，先完成当前子任务。",
            "[上下文提示] 已使用约 92%：即将生成摘要。把当前进度写入 update_plan 或答复，避免细节丢失。",
        )
    }
}
