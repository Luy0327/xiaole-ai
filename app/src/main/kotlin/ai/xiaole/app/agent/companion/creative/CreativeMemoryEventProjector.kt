package ai.xiaole.app.agent.companion.creative

import org.json.JSONObject

internal data class CreativeMemoryEvent(
    val eventId: String,
    val eventType: String,
    val content: String,
    val occurredAt: Long,
    val importance: Int,
)

internal object CreativeMemoryEventProjector {
    fun projectCreated(project: JSONObject): CreativeMemoryEvent? {
        val projectId = project.optString("id")
        val title = project.optString("title").trim()
        if (projectId.isBlank() || title.isBlank()) return null
        return CreativeMemoryEvent(
            eventId = "creative-project:$projectId",
            eventType = "creative_project_created",
            content = "创作项目「$title」已建立，目标 ${project.optInt("target_chars")} 字。",
            occurredAt = project.optLong("created_at"),
            importance = EVENT_IMPORTANCE,
        )
    }

    fun projectMilestones(project: JSONObject, requestId: String? = null): List<CreativeMemoryEvent> {
        val projectId = project.optString("id")
        val projectTitle = project.optString("title")
        if (projectId.isBlank()) return emptyList()
        val chunks = project.optJSONArray("draft_chunks") ?: return emptyList()
        var previousChars = 0
        val events = mutableListOf<CreativeMemoryEvent>()
        for (index in 0 until chunks.length()) {
            val chunk = chunks.optJSONObject(index) ?: continue
            val chunkRequestId = chunk.optString("request_id")
            val text = chunk.optString("text")
            val currentChars = chunk.optInt("current_chars", previousChars + text.length)
            if (requestId == null || chunkRequestId == requestId) {
                val targetChars = chunk.optInt("target_chars", project.optInt("target_chars"))
                if (targetChars > 0 && chunkRequestId.isNotBlank()) {
                    for (percent in MILESTONE_PERCENTS) {
                        val threshold = (targetChars * percent + 99) / 100
                        if (previousChars < threshold && currentChars >= threshold) {
                            events += CreativeMemoryEvent(
                                eventId = "creative-milestone-v2:$projectId:$chunkRequestId:$percent",
                                eventType = "creative_milestone",
                                content = "创作项目「$projectTitle」首次达到目标 $percent%（$threshold/$targetChars 字）。",
                                occurredAt = chunk.optLong("created_at"),
                                importance = EVENT_IMPORTANCE,
                            )
                        }
                    }
                }
                if (requestId != null) return events
            }
            previousChars = currentChars
        }
        return events
    }

    fun all(project: JSONObject): List<CreativeMemoryEvent> =
        listOfNotNull(projectCreated(project)) + projectMilestones(project)

    private const val EVENT_IMPORTANCE = 30
    private val MILESTONE_PERCENTS = listOf(25, 50, 75, 100)
}
