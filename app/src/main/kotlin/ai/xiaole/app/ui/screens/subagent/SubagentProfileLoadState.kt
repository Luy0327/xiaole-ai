package ai.xiaole.app.ui.screens.subagent

internal enum class SubagentProfilesPresentation { LOADING, ERROR, EMPTY, CONTENT }

internal fun subagentProfilesPresentation(
    isLoading: Boolean,
    failure: String?,
    profiles: List<*>,
): SubagentProfilesPresentation = when {
    isLoading -> SubagentProfilesPresentation.LOADING
    failure != null -> SubagentProfilesPresentation.ERROR
    profiles.isEmpty() -> SubagentProfilesPresentation.EMPTY
    else -> SubagentProfilesPresentation.CONTENT
}
