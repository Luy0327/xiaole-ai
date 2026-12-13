package ai.xiaole.app.agent.memory.reflect

internal enum class ReflectRoute { LIGHT_RECALL, REFLECT, EXPLICIT_REFLECT_REQUIRED }

internal data class ReflectRouteDecision(
    val route: ReflectRoute,
    val reasonCategory: String,
    /** Router output is telemetry only; no route may invoke Reflect implicitly. */
    val shouldExecuteReflect: Boolean = false,
)

internal object MemoryReflectRouter {
    private val synthesisTerms = listOf("综合", "对比", "比较", "规律", "趋势", "分析", "总结", "找出共同")
    private val temporalTerms = listOf("过去", "最近几个月", "这几个月", "长期", "一直以来", "以前", "这段时间", "历来")
    private val directTerms = listOf("是什么", "喜欢什么", "哪一条", "来自哪里", "来源", "记得吗", "有没有记录")

    fun classify(prompt: String): ReflectRouteDecision {
        val normalized = prompt.trim().lowercase()
        if (normalized.isBlank()) return ReflectRouteDecision(ReflectRoute.EXPLICIT_REFLECT_REQUIRED, "ambiguous_or_empty")
        if (directTerms.any(normalized::contains)) return ReflectRouteDecision(ReflectRoute.LIGHT_RECALL, "direct_fact_or_source")
        val hasSynthesis = synthesisTerms.any(normalized::contains)
        val hasTemporal = temporalTerms.any(normalized::contains)
        val hasRecentOnly = "最近" in normalized || "近期" in normalized
        return when {
            hasSynthesis && hasTemporal -> ReflectRouteDecision(ReflectRoute.REFLECT, "cross_time_synthesis")
            hasSynthesis -> ReflectRouteDecision(ReflectRoute.REFLECT, "synthesis_request")
            hasTemporal || hasRecentOnly -> ReflectRouteDecision(ReflectRoute.EXPLICIT_REFLECT_REQUIRED, "temporal_but_ambiguous")
            else -> ReflectRouteDecision(ReflectRoute.LIGHT_RECALL, "ordinary_recall")
        }
    }
}
