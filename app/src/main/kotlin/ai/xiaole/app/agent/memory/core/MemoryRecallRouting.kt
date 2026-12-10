package ai.xiaole.app.agent.memory.core

internal enum class MemoryLayer(val wireName: String) {
    FACT("fact"),
    EXPERIENCE("experience"),
    RELATIONSHIP("relationship"),
    GOAL("goal"),
    SKILL("skill"),
    NOTE("note");

    companion object {
        fun from(memoryKind: String, dimension: String = ""): MemoryLayer {
            val kind = memoryKind.trim().lowercase()
            val type = dimension.trim().lowercase()
            return when {
                type in RELATIONSHIP_EVENT_TYPES || kind in RELATIONSHIP_KINDS -> RELATIONSHIP
                type in GOAL_EVENT_TYPES || kind in GOAL_KINDS -> GOAL
                kind in SKILL_KINDS -> SKILL
                kind == "note" -> NOTE
                kind in EXPERIENCE_KINDS -> EXPERIENCE
                else -> FACT
            }
        }

        private val RELATIONSHIP_EVENT_TYPES = setOf("relationship_change", "anniversary")
        private val GOAL_EVENT_TYPES = setOf("creative_project_created", "plan_created", "project_created")
        private val RELATIONSHIP_KINDS = setOf("relationship", "social")
        private val GOAL_KINDS = setOf("goal", "project")
        private val SKILL_KINDS = setOf("skill", "procedure", "lesson")
        private val EXPERIENCE_KINDS = setOf("experience", "event", "diary", "dream")
    }
}

internal enum class MemoryQueryIntent(val wireName: String) {
    CURRENT_STATE("current_state"),
    RELATIONSHIP("relationship"),
    EXPERIENCE("experience"),
    FACT("fact"),
    GOAL("goal"),
    SKILL("skill"),
    GENERAL("general");

    companion object {
        fun fromWire(value: String): MemoryQueryIntent? = entries.firstOrNull { it.wireName == value.trim().lowercase() }
    }
}

internal data class MemoryRecallRoute(
    val intent: MemoryQueryIntent,
    val orderedLayers: List<MemoryLayer>,
) {
    fun scoreMultiplier(layer: MemoryLayer): Double {
        val index = orderedLayers.indexOf(layer)
        return if (index < 0) 1.0 else 1.0 + ROUTE_SCORE_BONUS / (index + 1)
    }

    private companion object {
        const val ROUTE_SCORE_BONUS = 0.12
    }
}

internal object MemoryRecallRouter {
    fun route(query: String, explicitIntent: MemoryQueryIntent? = null): MemoryRecallRoute {
        val intent = explicitIntent ?: inferIntent(query)
        val layers = when (intent) {
            MemoryQueryIntent.CURRENT_STATE -> listOf(
                MemoryLayer.GOAL, MemoryLayer.FACT, MemoryLayer.EXPERIENCE,
                MemoryLayer.RELATIONSHIP, MemoryLayer.SKILL, MemoryLayer.NOTE,
            )
            MemoryQueryIntent.RELATIONSHIP -> listOf(
                MemoryLayer.RELATIONSHIP, MemoryLayer.EXPERIENCE, MemoryLayer.FACT,
                MemoryLayer.GOAL, MemoryLayer.SKILL, MemoryLayer.NOTE,
            )
            MemoryQueryIntent.EXPERIENCE -> listOf(
                MemoryLayer.EXPERIENCE, MemoryLayer.RELATIONSHIP, MemoryLayer.GOAL,
                MemoryLayer.FACT, MemoryLayer.SKILL, MemoryLayer.NOTE,
            )
            MemoryQueryIntent.FACT -> listOf(
                MemoryLayer.FACT, MemoryLayer.RELATIONSHIP, MemoryLayer.EXPERIENCE,
                MemoryLayer.GOAL, MemoryLayer.SKILL, MemoryLayer.NOTE,
            )
            MemoryQueryIntent.GOAL -> listOf(
                MemoryLayer.GOAL, MemoryLayer.EXPERIENCE, MemoryLayer.FACT,
                MemoryLayer.SKILL, MemoryLayer.RELATIONSHIP, MemoryLayer.NOTE,
            )
            MemoryQueryIntent.SKILL -> listOf(
                MemoryLayer.SKILL, MemoryLayer.EXPERIENCE, MemoryLayer.FACT,
                MemoryLayer.GOAL, MemoryLayer.RELATIONSHIP, MemoryLayer.NOTE,
            )
            MemoryQueryIntent.GENERAL -> emptyList()
        }
        return MemoryRecallRoute(intent, layers)
    }

    private fun inferIntent(query: String): MemoryQueryIntent {
        val normalized = query.trim().lowercase()
        return when {
            CURRENT_STATE_TERMS.any(normalized::contains) -> MemoryQueryIntent.CURRENT_STATE
            GOAL_TERMS.any(normalized::contains) -> MemoryQueryIntent.GOAL
            RELATIONSHIP_TERMS.any(normalized::contains) -> MemoryQueryIntent.RELATIONSHIP
            SKILL_TERMS.any(normalized::contains) -> MemoryQueryIntent.SKILL
            EXPERIENCE_TERMS.any(normalized::contains) -> MemoryQueryIntent.EXPERIENCE
            FACT_TERMS.any(normalized::contains) -> MemoryQueryIntent.FACT
            else -> MemoryQueryIntent.GENERAL
        }
    }

    private val CURRENT_STATE_TERMS = listOf("当前", "现在", "目前", "下一步", "进度", "状态", "进行中", "还剩", "接下来")
    private val GOAL_TERMS = listOf("目标", "计划", "项目", "创作", "写作", "打算", "待办")
    private val RELATIONSHIP_TERMS = listOf("关系", "朋友", "家人", "伴侣", "称呼", "边界", "相处", "认识")
    private val SKILL_TERMS = listOf("怎么做", "方法", "策略", "步骤", "技能", "流程", "教训")
    private val EXPERIENCE_TERMS = listOf("经历", "哪次", "上次", "之前", "一起", "发生", "回忆", "那天")
    private val FACT_TERMS = listOf("喜欢", "偏好", "习惯", "住在", "工作", "身份", "事实", "资料")
}
