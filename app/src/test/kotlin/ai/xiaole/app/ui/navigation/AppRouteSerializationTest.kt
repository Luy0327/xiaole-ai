package ai.xiaole.app.ui.navigation

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AppRouteSerializationTest {
    @Test
    fun taskDetailOptionalRunIdRoundTripsAndOldPayloadStillDecodes() {
        val json = Json { ignoreUnknownKeys = true }
        val route = AppRoute.TaskDetail("chat", "task-1", runId = "run-1")
        val encoded = json.encodeToString<AppRoute>(route)
        val decoded = json.decodeFromString<AppRoute>(encoded)
        val oldPayload = json.parseToJsonElement(encoded).jsonObject - "runId"
        val oldRoute = json.decodeFromString<AppRoute>(json.encodeToString(oldPayload))

        assertEquals(route, decoded)
        assertEquals(AppRoute.TaskDetail("chat", "task-1"), oldRoute)
    }

    @Test
    fun allRoutesRoundTripWithMiuixNavJsonConfiguration() {
        val routes = listOf<AppRoute>(
            AppRoute.Chat,
            AppRoute.Tasks(),
            AppRoute.Capabilities,
            AppRoute.CapabilityDetail("companion"),
            AppRoute.Autonomy,
            AppRoute.Terminal,
            AppRoute.WebToolsSettings,
            AppRoute.ImageGenSettings,
            AppRoute.ImageGenGallery,
            AppRoute.Skills,
            AppRoute.Tasks(AppRoute.Tasks.Segment.SCHEDULED),
            AppRoute.TaskDetail("scheduled_task", "task-1"),
            AppRoute.ScheduledTaskEditor(),
            AppRoute.ScheduledTaskEditor(taskId = "task-1"),
            AppRoute.ScheduledTaskEditor(presetId = "evening_briefing"),
            AppRoute.Subagents,
            AppRoute.ModelAssignment,
            AppRoute.Characters,
            AppRoute.CharacterDetail("character"),
            AppRoute.CharacterEditor(),
            AppRoute.CharacterEditor("character"),
            AppRoute.CharacterPersona,
            AppRoute.CharacterMemory("character"),
            AppRoute.SystemHealth,
            AppRoute.Settings,
            AppRoute.AppearanceSettings,
            AppRoute.SpeechSettings,
            AppRoute.DataBackup,
            AppRoute.Memory,
            AppRoute.CompanionLife,
            AppRoute.CompanionRelationships,
            AppRoute.CompanionPersonMemory,
            AppRoute.LinuxEnvironment,
            AppRoute.SharedFolders,
            AppRoute.Workspace,
            AppRoute.LinuxFiles("alpine"),
            AppRoute.ModelProviders,
            AppRoute.CommunityCatalog,
            AppRoute.CommunityCatalogProvider("provider"),
            AppRoute.McpServers,
            AppRoute.McpServerDetail("mcp-server"),
            AppRoute.ModelProviderDetail("provider"),
            AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible),
            AppRoute.ModelProviderNew(NewProviderType.Anthropic),
            AppRoute.ModelProviderNew(NewProviderType.Gemini),
        )
        val json = Json { ignoreUnknownKeys = true }

        val encoded = json.encodeToString(routes)

        assertEquals(routes, json.decodeFromString<List<AppRoute>>(encoded))
    }
}
