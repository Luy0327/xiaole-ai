package ai.xiaole.app.ui.screens.companion

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ai.xiaole.app.R
import ai.xiaole.app.ui.components.ScaffoldPage
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenPageSection
import ai.xiaole.app.ui.design.LumenSettingRow
import ai.xiaole.app.ui.design.LumenSpace
import ai.xiaole.app.ui.design.LumenType
import ai.xiaole.app.ui.model.CompanionLifeUiState
import ai.xiaole.app.ui.model.CompanionPersonMemoryUiState
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import ai.xiaole.app.ui.model.CompanionStudioUiState
import ai.xiaole.app.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TextButton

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
    var showAllProjects by rememberSaveable(ownerLabel) { mutableStateOf(false) }
    val lifeSummary = stringResource(
        R.string.ui2_companion_overview_life_summary,
        life.plans.size,
        if (life.diary.isBlank()) stringResource(R.string.memory_empty_title) else life.diary.take(48),
    )
    val relationshipSummary = stringResource(
        R.string.ui2_companion_overview_relationship_summary,
        relationship.nickname.ifBlank { relationship.relationLabel },
        relationship.anniversaries.size,
    )

    ScaffoldPage(
        title = stringResource(R.string.ui2_companion_overview),
        onBack = onBack,
    ) {
        if (ownerLabel != null) {
            item(key = "companion-overview-owner") {
                Column(modifier = Modifier.padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X8)) {
                    BasicText(
                        text = ownerLabel,
                        style = LumenType.Title2.copy(color = Lumen.colors.label1),
                    )
                }
            }
        }
        item(key = "companion-overview-summary") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            ) {
                if (!life.isLoading && life.notice == null) {
                    LumenSettingRow(
                        title = stringResource(R.string.companion_life_title),
                        summary = lifeSummary,
                    )
                }
                if (!relationship.isLoading && relationship.notice == null) {
                    LumenSettingRow(
                        title = stringResource(R.string.companion_relationship_title),
                        summary = relationshipSummary,
                    )
                }
                if (!people.isLoading && people.notice == null) {
                    LumenSettingRow(
                        title = stringResource(R.string.person_memory_title),
                        summary = stringResource(R.string.ui2_companion_overview_people_summary, people.people.size),
                    )
                }
                if (life.isLoading || relationship.isLoading || people.isLoading) {
                    LumenSettingRow(title = stringResource(R.string.ui2_companion_overview_unavailable))
                }
                val notices = listOfNotNull(life.notice, relationship.notice, people.notice).distinct()
                if (notices.isNotEmpty()) {
                    LumenSettingRow(title = stringResource(R.string.ui2_companion_overview_unavailable), summary = notices.joinToString("\n"))
                }
            }
        }
        item(key = "companion-overview-navigation") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
                contentPadding = LumenSpace.X8,
            ) {
                LumenSettingRow(
                    title = stringResource(R.string.companion_life_title),
                    onClick = { onNavigate(AppRoute.CompanionLife) },
                    trailing = { NavigationChevron() },
                )
                LumenSettingRow(
                    title = stringResource(R.string.companion_relationship_title),
                    onClick = { onNavigate(AppRoute.CompanionRelationships) },
                    trailing = { NavigationChevron() },
                )
                LumenSettingRow(
                    title = stringResource(R.string.companion_proactive_settings),
                    onClick = { onNavigate(AppRoute.CompanionProactive) },
                    trailing = { NavigationChevron() },
                )
                LumenSettingRow(
                    title = stringResource(R.string.person_memory_title),
                    onClick = { onNavigate(AppRoute.CompanionPersonMemory) },
                    trailing = { NavigationChevron() },
                )
            }
        }
        item(key = "companion-overview-studio") {
            LumenPageSection(
                modifier = Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8),
            ) {
                LumenSettingRow(
                    title = stringResource(R.string.companion_studio_title),
                    summary = when {
                        studio.isLoading -> stringResource(R.string.ui2_companion_overview_unavailable)
                        !studio.isAvailable -> stringResource(R.string.companion_studio_open_role_hint)
                        else -> stringResource(R.string.companion_studio_project_count, studio.projects.size)
                    },
                )
                (if (showAllProjects) studio.projects else studio.projects.take(5)).forEach { project ->
                    LumenSettingRow(
                        title = project.title,
                        summary = listOf(project.workType, project.status)
                            .filter(String::isNotBlank)
                            .joinToString(" · "),
                    )
                }
                if (studio.projects.size > 5) {
                    TextButton(text = stringResource(if (showAllProjects) R.string.ui_show_fewer_items else R.string.ui_show_all_items,
                        studio.projects.size), onClick = { showAllProjects = !showAllProjects })
                }
                studio.together?.let { session ->
                    LumenSettingRow(
                        title = stringResource(R.string.companion_together_title),
                        summary = listOf(
                            session.mode,
                            session.mediaTitle,
                            session.goal,
                            session.progress,
                            session.currentStep,
                        ).filter(String::isNotBlank).joinToString(" · ").ifBlank { session.note },
                    )
                }
            }
        }
    }
}


@Composable
private fun NavigationChevron() {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = Lumen.colors.label3,
    )
}
