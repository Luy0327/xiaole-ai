package ai.xiaole.app.ui.screens.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.model.CompanionLifeUiState
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import ai.xiaole.app.ui.model.CompanionStudioUiState
import ai.xiaole.app.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun CompanionOverviewScreen(
    life: CompanionLifeUiState,
    relationship: CompanionRelationshipUiState,
    people: CompanionPersonMemoryUiState,
    studio: CompanionStudioUiState = CompanionStudioUiState(isLoading = false),
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val ownerLabel = when {
        life.ownerLabel.isNotBlank() -> life.ownerLabel
        relationship.ownerLabel.isNotBlank() -> relationship.ownerLabel
        people.ownerLabel.isNotBlank() -> people.ownerLabel
        else -> null
    }
    ScaffoldPage(
        title = stringResource(R.string.ui2_companion_overview),
        onBack = onBack,
    ) {
        item(key = "companion-overview-summary") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ownerLabel?.let { BasicComponent(title = it) }
                    if (!life.isLoading && life.notice == null) {
                        BasicComponent(
                            title = stringResource(R.string.companion_life_title),
                            summary = stringResource(
                                R.string.ui2_companion_overview_life_summary,
                                life.plans.size,
                                if (life.diary.isBlank()) stringResource(R.string.memory_empty_title) else life.diary.take(48),
                            ),
                        )
                    }
                    if (!relationship.isLoading && relationship.notice == null) {
                        BasicComponent(
                            title = stringResource(R.string.companion_relationship_title),
                            summary = stringResource(
                                R.string.ui2_companion_overview_relationship_summary,
                                relationship.nickname.ifBlank { relationship.relationLabel },
                                relationship.anniversaries.size,
                            ),
                        )
                    }
                    if (!people.isLoading && people.notice == null) {
                        BasicComponent(
                            title = stringResource(R.string.person_memory_title),
                            summary = stringResource(R.string.ui2_companion_overview_people_summary, people.people.size),
                        )
                    }
                    if (life.isLoading || relationship.isLoading || people.isLoading) {
                        BasicComponent(title = stringResource(R.string.ui2_companion_overview_unavailable))
                    }
                }
            }
        }
        item(key = "companion-overview-life") {
            ArrowPreference(
                title = stringResource(R.string.companion_life_title),
                onClick = { onNavigate(AppRoute.CompanionLife) },
            )
        }
        item(key = "companion-overview-relationship") {
            ArrowPreference(
                title = stringResource(R.string.companion_relationship_title),
                onClick = { onNavigate(AppRoute.CompanionRelationships) },
            )
        }
        item(key = "companion-overview-proactive") {
            ArrowPreference(
                title = stringResource(R.string.companion_proactive_settings),
                onClick = { onNavigate(AppRoute.CompanionProactive) },
            )
        }
        item(key = "companion-overview-people") {
            ArrowPreference(
                title = stringResource(R.string.person_memory_title),
                onClick = { onNavigate(AppRoute.CompanionPersonMemory) },
            )
        }
        item(key = "companion-overview-studio") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.companion_studio_title),
                        summary = if (studio.isLoading) {
                            stringResource(R.string.ui2_companion_overview_unavailable)
                        } else if (!studio.isAvailable) {
                            stringResource(R.string.companion_studio_open_role_hint)
                        } else {
                            stringResource(
                                R.string.companion_studio_project_count,
                                studio.projects.size,
                            )
                        },
                    )
                    studio.projects.take(5).forEach { project ->
                        BasicComponent(
                            title = project.title,
                            summary = listOf(project.workType, project.status)
                                .filter(String::isNotBlank)
                                .joinToString(" · "),
                        )
                    }
                    studio.together?.let { session ->
                        BasicComponent(
                            title = stringResource(R.string.companion_together_title),
                            summary = listOf(
                                session.mode,
                                session.mediaTitle,
                                session.goal,
                                session.progress,
                                session.currentStep,
                            ).filter(String::isNotBlank).joinToString(" · ")
                                .ifBlank { session.note },
                        )
                    }
                }
            }
        }
    }
}
