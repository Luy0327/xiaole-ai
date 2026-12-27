package io.github.luy.xiaoleai.ui.state

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.agent.skill.BuiltinSkillGroup
import io.github.luy.xiaoleai.agent.skill.PLUGIN_SKILL_SOURCE
import io.github.luy.xiaoleai.agent.skill.SkillGroupError
import io.github.luy.xiaoleai.agent.skill.SkillGroupException
import io.github.luy.xiaoleai.agent.skill.SkillPackageExporter
import io.github.luy.xiaoleai.agent.skill.SkillRuntime
import io.github.luy.xiaoleai.data.library.ManagedGroupStore
import io.github.luy.xiaoleai.ui.model.AgentSkillsUiState
import io.github.luy.xiaoleai.ui.model.SkillGroupUi
import io.github.luy.xiaoleai.ui.model.SkillItemUi
import io.github.luy.xiaoleai.ui.model.SkillNoticeUi
import io.github.luy.xiaoleai.ui.model.SkillReplacementUi
import io.github.luy.xiaoleai.ui.model.canDeletePlugin
import io.github.luy.xiaoleai.ui.model.canDeleteUserSkill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

/** Skills 管理页状态：列表、开关、删除与本地 ZIP 安装的二次确认流程。 */
internal class AgentSkillsStore(
    context: Context,
    private val scope: CoroutineScope,
    skillZipImportGateway: SkillZipImportGateway? = null,
) {
    private val appContext = context.applicationContext
    private val skillZipImportGateway = skillZipImportGateway ?: CoreSkillZipImportGateway(appContext)
    private var skillNoticeSequence = 0L
    /** 待安装 ZIP 的读取方式：系统文件选择器的 content URI，或 Skill 库下载到缓存的归档；替换确认时重新读取。 */
    private var pendingSkillZipSource: (() -> InputStream)? = null
    private var pendingSkillZipSha256: String? = null
    private var pendingImportGroupId: String? = null
    /** 当前安装流程的来源：Skill 为 user，插件库安装为 plugin。 */
    private var pendingInstallSource: String = "user"
    private val toggleMutex = Mutex()
    private val toggleGeneration = HashMap<String, Long>()
    private val toggleRevision = AtomicLong(0L)
    private var pendingToggleCount = 0

    var skillsState by mutableStateOf(AgentSkillsUiState(isLoading = true))
        private set

    /** 插件页使用的已安装扩展包；与 Skill 共用安装与启停，但按来源分开。 */
    var pluginsState by mutableStateOf(AgentSkillsUiState(isLoading = true))
        private set

    /** 插件分组：与 Module 共用同一套分组文件格式和弹窗交互，但不进 Skill 分组。 */
    val pluginGroups = ManagedGroupsController(ManagedGroupStore.plugins(appContext), scope)

    /** 插件 ZIP 导入与远端库安装共用同一流程；直接通过 Store 的导入入口登记为 plugin。 */
    fun importPluginZip(uriValue: String) {
        val uri = runCatching { Uri.parse(uriValue) }.getOrNull()
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT } ?: return
        if (mutationPending) return
        startSkillZipInstall(installSource = PLUGIN_SKILL_SOURCE) {
            appContext.contentResolver.openInputStream(uri)
                ?: error(appContext.getString(R.string.state_ui_unable_to_open_selection_9f0004))
        }
    }

    /** 分组操作失败原因，显示在插件页分组卡片下方；与安装通知分开，避免被安装弹窗覆盖。 */
    val pluginGroupNotice: String?
        get() = pluginGroups.notice?.message

    fun refreshSkills() {
        val startRevision = toggleRevision.get()
        scope.launch(Dispatchers.IO) {
            val snapshot = runCatching {
                SkillRuntime.createIndexService(appContext)
                    .listGroupedSkillsForManagement(forceRefresh = true)
            }.getOrElse {
                withContext(Dispatchers.Main) {
                    val notice = skillsState.notice ?: newSkillNotice(
                        title = appContext.getString(R.string.state_unable_to_read_skills_599082),
                        message = appContext.getString(R.string.state_the_skill_list_is_temporarily_unavailable_please_try_29b0be),
                        isError = true,
                    )
                    skillsState = skillsState.copy(isLoading = false, notice = notice)
                    pluginsState = pluginsState.copy(isLoading = false, notice = notice)
                }
                return@launch
            }
            val allItems = snapshot.skills.map { entry ->
                val capabilities = buildList {
                    if (entry.hasScripts) add("scripts")
                    if (entry.hasReferences) add("references")
                    if (entry.hasAssets) add("assets")
                    if (entry.hasEvals) add("evals")
                }
                SkillItemUi(
                    id = entry.id,
                    name = entry.name,
                    description = entry.description,
                    source = entry.source,
                    enabled = entry.enabled,
                    installed = entry.installed,
                    capabilities = capabilities,
                )
            }
            val (pluginItems, skillItems) = allItems.partition { it.source == PLUGIN_SKILL_SOURCE }
            val skillIds = skillItems.mapTo(hashSetOf()) { it.id }
            val skillGroups = snapshot.groups.map { group ->
                SkillGroupUi(
                    id = group.id,
                    name = group.displayName(appContext),
                    skillIds = group.skillIds.filter { it in skillIds },
                )
            }
            withContext(Dispatchers.Main) {
                if (pendingToggleCount > 0 || skillsState.isUpdatingGroups) return@withContext
                if (toggleRevision.get() != startRevision) {
                    refreshSkills()
                } else {
                    skillsState = skillsState.copy(skills = skillItems, groups = skillGroups, isLoading = false)
                    pluginsState = pluginsState.copy(skills = pluginItems, isLoading = false)
                    pluginGroups.load(pluginItems.filter { it.installed }.mapTo(mutableSetOf()) { it.id })
                }
            }
        }
    }

    fun toggleSkill(skillId: String, enabled: Boolean) {
        toggleSkills(setOf(skillId), enabled) {
            SkillRuntime.createIndexService(appContext).setSkillEnabled(skillId, enabled)
        }
    }

    fun toggleGroup(groupId: String, enabled: Boolean) {
        val group = skillsState.groups.firstOrNull { it.id == groupId } ?: return
        toggleSkills(group.skillIds.toSet(), enabled) {
            SkillRuntime.createIndexService(appContext).setSkillGroupEnabled(groupId, enabled)
        }
    }

    private fun toggleSkills(ids: Set<String>, enabled: Boolean, persist: () -> Unit) {
        if (mutationPending) return
        val previous = (skillsState.skills + pluginsState.skills)
            .filter { it.id in ids && it.installed && it.enabled != enabled }
        if (previous.isEmpty()) return
        val generations = previous.associate { item ->
            val generation = (toggleGeneration[item.id] ?: 0L) + 1L
            toggleGeneration[item.id] = generation
            item.id to generation
        }
        pendingToggleCount++
        toggleRevision.incrementAndGet()
        val optimisticallyEnabled: (SkillItemUi) -> SkillItemUi = { item ->
            if (item.id in generations) item.copy(enabled = enabled) else item
        }
        skillsState = skillsState.copy(skills = skillsState.skills.map(optimisticallyEnabled))
        pluginsState = pluginsState.copy(skills = pluginsState.skills.map(optimisticallyEnabled))
        scope.launch(Dispatchers.Main.immediate) {
            toggleMutex.withLock {
                val succeeded = withContext(Dispatchers.IO) {
                    runCatching(persist).isSuccess
                }
                pendingToggleCount--
                toggleRevision.incrementAndGet()
                if (!succeeded) {
                    val rollback = previous.associateBy { it.id }
                    val notice = newSkillNotice(
                        title = appContext.getString(R.string.state_unable_to_update_skills_04e56c),
                        message = appContext.getString(R.string.state_the_skill_switch_has_not_changed_please_try_again_la_fa262f),
                        isError = true,
                    )
                    val restored: (SkillItemUi) -> SkillItemUi = { item ->
                        if (item.id in generations && toggleGeneration[item.id] == generations[item.id]) {
                            item.copy(enabled = rollback.getValue(item.id).enabled)
                        } else {
                            item
                        }
                    }
                    skillsState = skillsState.copy(skills = skillsState.skills.map(restored), notice = notice)
                    pluginsState = pluginsState.copy(skills = pluginsState.skills.map(restored), notice = notice)
                }
                if (pendingToggleCount == 0) refreshSkills()
            }
        }
    }

    fun selectImportGroup(groupId: String) {
        if (!mutationPending && skillsState.groups.any { it.id == groupId }) {
            skillsState = skillsState.copy(importGroupId = groupId)
        }
    }

    fun createGroup(name: String) {
        if (mutationPending) return
        val normalized = name.trim()
        val error = when {
            normalized.isBlank() -> R.string.maple_skills_group_name_required
            normalized.length > 80 -> R.string.maple_skills_group_name_too_long
            skillsState.groups.any { it.name.equals(normalized, ignoreCase = true) } ->
                R.string.maple_skills_group_name_duplicate
            else -> null
        }
        if (error != null) {
            skillsState = skillsState.copy(notice = newSkillNotice(
                title = appContext.getString(R.string.maple_skills_group_operation_failed),
                message = appContext.getString(error),
                isError = true,
            ))
            return
        }
        updateGroups { SkillRuntime.createIndexService(appContext).createSkillGroup(normalized) }
    }

    fun moveSkill(skillId: String, groupId: String) {
        val installed = (skillsState.skills + pluginsState.skills).any { it.id == skillId && it.installed }
        if (!installed) return
        updateGroups {
            SkillRuntime.createIndexService(appContext).moveSkillToGroup(skillId, groupId)
            null
        }
    }

    fun moveGroup(groupId: String, offset: Int) {
        updateGroups {
            SkillRuntime.createIndexService(appContext).moveSkillGroup(groupId, offset)
            null
        }
    }

    private fun updateGroups(operation: () -> String?) {
        if (mutationPending) return
        skillsState = skillsState.copy(isUpdatingGroups = true, notice = null)
        toggleRevision.incrementAndGet()
        scope.launch(Dispatchers.Main.immediate) {
            toggleMutex.withLock {
                val result = withContext(Dispatchers.IO) { runCatching(operation) }
                toggleRevision.incrementAndGet()
                skillsState = skillsState.copy(
                    isUpdatingGroups = false,
                    importGroupId = result.getOrNull() ?: skillsState.importGroupId,
                    notice = result.exceptionOrNull()?.let { error ->
                        newSkillNotice(
                            title = appContext.getString(R.string.maple_skills_group_operation_failed),
                            message = groupFailureMessage(error),
                            isError = true,
                        )
                    },
                )
                refreshSkills()
            }
        }
    }

    private val mutationPending: Boolean
        get() = skillsState.isImporting || skillsState.busySkillId != null || skillsState.isUpdatingGroups

    private fun groupFailureMessage(error: Throwable): String = when (error) {
        is SkillGroupException -> appContext.getString(when (error.reason) {
            SkillGroupError.NAME_REQUIRED -> R.string.maple_skills_group_name_required
            SkillGroupError.NAME_TOO_LONG -> R.string.maple_skills_group_name_too_long
            SkillGroupError.NAME_DUPLICATE -> R.string.maple_skills_group_name_duplicate
            SkillGroupError.GROUP_NOT_FOUND -> R.string.maple_skills_group_not_found
            SkillGroupError.SKILL_NOT_FOUND -> R.string.maple_skills_group_skill_not_found
        })
        else -> error.localizedMessage?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    }

    fun deleteSkill(skillId: String) {
        if (mutationPending) return
        val skill = (skillsState.skills + pluginsState.skills).firstOrNull { it.id == skillId }
            ?.takeIf { it.canDeleteUserSkill || it.canDeletePlugin }
            ?: return
        val skillName = skill.name.safeSkillDisplayName()
        skillsState = skillsState.copy(busySkillId = skillId, notice = null)
        pluginsState = pluginsState.copy(busySkillId = skillId, notice = null)
        scope.launch(Dispatchers.IO) {
            val succeeded = runCatching {
                SkillRuntime.createIndexService(appContext).deleteSkill(skillId)
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                val notice = if (succeeded) {
                    newSkillNotice(
                        title = appContext.getString(R.string.state_skill_has_been_deleted_34c29b),
                        message = appContext.getString(R.string.skill_deleted_message, skillName),
                        isError = false,
                    )
                } else {
                    newSkillNotice(
                        title = appContext.getString(R.string.state_unable_to_delete_skill_1583c9),
                        message = appContext.getString(R.string.state_deletion_is_not_complete_eta_will_try_to_recover_whe_c4297e),
                        isError = true,
                    )
                }
                val pluginSource = skill.source == PLUGIN_SKILL_SOURCE
                skillsState = skillsState.copy(
                    busySkillId = null,
                    notice = notice.takeUnless { pluginSource },
                )
                pluginsState = pluginsState.copy(
                    busySkillId = null,
                    notice = notice.takeIf { pluginSource },
                )
            }
            refreshSkills()
        }
    }

    fun importSkillZip(uriValue: String) {
        if (mutationPending) return
        val uri = runCatching { Uri.parse(uriValue) }.getOrNull()
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
        if (uri == null) {
            skillsState = skillsState.copy(
                notice = newSkillNotice(
                    title = appContext.getString(R.string.state_unable_to_read_skill_pack_a53563),
                    message = appContext.getString(R.string.state_please_select_the_zip_file_provided_by_the_system_fi_fea145),
                    isError = true,
                ),
            )
            return
        }
        val source: () -> InputStream = {
            appContext.contentResolver.openInputStream(uri)
                ?: error(appContext.getString(R.string.state_ui_unable_to_open_selection_9f0004))
        }
        startSkillZipInstall(source = source)
    }

    /** 安装 Skill 库下载并打包好的归档；同名用户 Skill 走与本地 ZIP 相同的替换确认。 */
    fun installSkillArchive(archive: File) {
        if (mutationPending) return
        startSkillZipInstall { archive.inputStream() }
    }

    /**
     * 安装插件库下载并打包好的扩展包：与 Skill 共用同一安装器、目录与恢复事务，
     * 只是注册来源记为 plugin，Skills 页不显示，插件页按来源读取。
     */
    fun installPluginArchive(archive: File) {
        if (mutationPending) return
        startSkillZipInstall(installSource = "plugin") { archive.inputStream() }
    }

    private fun startSkillZipInstall(installSource: String = "user", source: () -> InputStream) {
        pendingSkillZipSource = source
        pendingSkillZipSha256 = null
        // 插件不进入 Skill 分组；只有 Skill 安装才记录目标分组。
        pendingImportGroupId = if (installSource == PLUGIN_SKILL_SOURCE) null else skillsState.importGroupId
        pendingInstallSource = installSource
        launchSkillZipImport(
            openStream = source,
            replaceUserSkill = false,
            expectedReplacementId = null,
            expectedArchiveSha256 = null,
            installSource = installSource,
        )
    }

    fun confirmSkillZipReplacement() {
        if (mutationPending) return
        val source = pendingSkillZipSource
        if (source == null) {
            pendingSkillZipSha256 = null
            skillsState = skillsState.copy(
                replacement = null,
                notice = newSkillNotice(
                    title = appContext.getString(R.string.state_unable_to_continue_installation_136d7c),
                    message = appContext.getString(R.string.state_skill_pack_is_no_longer_available_please_select_the__7cdfb4),
                    isError = true,
                ),
            )
            return
        }
        val replacementId = skillsState.replacement?.id
        val archiveSha256 = pendingSkillZipSha256
        if (replacementId == null || archiveSha256 == null) {
            pendingSkillZipSource = null
            pendingSkillZipSha256 = null
            skillsState = skillsState.copy(
                replacement = null,
                notice = newSkillNotice(
                    title = appContext.getString(R.string.state_unable_to_continue_installation_136d7c),
                    message = appContext.getString(R.string.state_replacement_confirmation_has_expired_please_select_t_fce9f2),
                    isError = true,
                ),
            )
            return
        }
        launchSkillZipImport(
            openStream = source,
            replaceUserSkill = true,
            expectedReplacementId = replacementId,
            expectedArchiveSha256 = archiveSha256,
            installSource = pendingInstallSource,
        )
    }

    fun cancelSkillZipReplacement() {
        if (skillsState.isImporting) return
        pendingSkillZipSource = null
        pendingSkillZipSha256 = null
        pendingImportGroupId = null
        pendingInstallSource = "user"
        skillsState = skillsState.copy(replacement = null)
        pluginsState = pluginsState.copy(replacement = null)
    }

    private fun launchSkillZipImport(
        openStream: () -> InputStream,
        replaceUserSkill: Boolean,
        expectedReplacementId: String?,
        expectedArchiveSha256: String?,
        installSource: String,
    ) {
        val pluginInstall = installSource == PLUGIN_SKILL_SOURCE
        skillsState = skillsState.copy(
            isImporting = true,
            replacement = null,
            notice = null,
        )
        if (pluginInstall) {
            pluginsState = pluginsState.copy(isImporting = true, replacement = null, notice = null)
        }
        scope.launch(Dispatchers.IO) {
            val outcome = runCatching {
                skillZipImportGateway.installLocalZip(
                    openStream = openStream,
                    replaceUserSkill = replaceUserSkill,
                    expectedReplacementId = expectedReplacementId,
                    expectedArchiveSha256 = expectedArchiveSha256,
                    source = installSource,
                )
            }.getOrElse {
                SkillZipImportOutcome.Failure(SkillZipImportOutcome.FailureCode.READ_FAILED)
            }
            val groupError = if (outcome is SkillZipImportOutcome.Success && !pluginInstall) {
                outcome.skills.singleOrNull()?.let { installed ->
                    runCatching {
                        SkillRuntime.createIndexService(appContext).moveSkillToGroup(
                            installed.id,
                            pendingImportGroupId ?: BuiltinSkillGroup.UNGROUPED.id,
                        )
                    }.exceptionOrNull()
                }
            } else null
            withContext(Dispatchers.Main) {
                applySkillZipImportOutcome(outcome, groupError, pluginInstall)
            }
        }
    }

    private fun applySkillZipImportOutcome(
        outcome: SkillZipImportOutcome,
        groupError: Throwable? = null,
        pluginInstall: Boolean = false,
    ) {
        fun publishNotice(notice: SkillNoticeUi) {
            skillsState = skillsState.copy(notice = notice)
            if (pluginInstall) pluginsState = pluginsState.copy(notice = notice)
        }
        when (outcome) {
            is SkillZipImportOutcome.Success -> {
                val installed = outcome.skills.singleOrNull()
                pendingSkillZipSource = null
                pendingSkillZipSha256 = null
                pendingImportGroupId = null
                pendingInstallSource = "user"
                val notice = if (installed == null) {
                    skillZipFailureNotice(SkillZipImportOutcome.FailureCode.MULTIPLE_SKILLS)
                } else if (groupError != null) {
                    newSkillNotice(
                        title = appContext.getString(R.string.maple_skills_group_operation_failed),
                        message = appContext.getString(
                            R.string.maple_skills_group_import_failed,
                            groupFailureMessage(groupError),
                        ),
                        isError = true,
                    )
                } else {
                    newSkillNotice(
                        title = appContext.getString(R.string.state_skill_installed_b07e54),
                        message = appContext.getString(
                            R.string.skill_enabled_message,
                            installed.name.safeSkillDisplayName(),
                        ),
                        isError = false,
                    )
                }
                skillsState = skillsState.copy(isImporting = false, replacement = null)
                if (pluginInstall) pluginsState = pluginsState.copy(isImporting = false, replacement = null)
                publishNotice(notice)
                if (installed != null) refreshSkills()
            }

            is SkillZipImportOutcome.Conflict -> {
                val conflict = outcome.skills.singleOrNull()
                val archiveSha256 = outcome.archiveSha256
                if (
                    conflict != null &&
                    conflict.source == pendingInstallSource &&
                    conflict.replaceAllowed &&
                    archiveSha256 != null
                ) {
                    val existingName = (skillsState.skills + pluginsState.skills)
                        .firstOrNull { it.id == conflict.id && it.installed }
                        ?.name
                        .orEmpty()
                        .ifBlank { conflict.name }
                    pendingSkillZipSha256 = archiveSha256
                    val replacement = SkillReplacementUi(
                        id = conflict.id,
                        name = existingName.safeSkillDisplayName(),
                    )
                    skillsState = skillsState.copy(isImporting = false, replacement = replacement, notice = null)
                    if (pluginInstall) {
                        pluginsState = pluginsState.copy(isImporting = false, replacement = replacement, notice = null)
                    }
                } else {
                    pendingSkillZipSource = null
                    pendingSkillZipSha256 = null
                    pendingInstallSource = "user"
                    skillsState = skillsState.copy(isImporting = false, replacement = null)
                    if (pluginInstall) pluginsState = pluginsState.copy(isImporting = false, replacement = null)
                    publishNotice(
                        skillZipFailureNotice(
                            when {
                                conflict?.source == "builtin" -> SkillZipImportOutcome.FailureCode.BUILTIN_CONFLICT
                                conflict != null && conflict.source == pendingInstallSource && conflict.replaceAllowed ->
                                    SkillZipImportOutcome.FailureCode.PACKAGE_CHANGED
                                // 同名被另一种来源占用：明确提示不可替换，而不是误判成包变化。
                                conflict != null && !conflict.replaceAllowed ->
                                    SkillZipImportOutcome.FailureCode.TARGET_NOT_REPLACEABLE
                                else -> SkillZipImportOutcome.FailureCode.MULTIPLE_SKILLS
                            },
                        ),
                    )
                }
            }

            is SkillZipImportOutcome.Failure -> {
                pendingSkillZipSource = null
                pendingSkillZipSha256 = null
                pendingInstallSource = "user"
                skillsState = skillsState.copy(isImporting = false, replacement = null)
                if (pluginInstall) pluginsState = pluginsState.copy(isImporting = false, replacement = null)
                publishNotice(skillZipFailureNotice(outcome.code))
                if (outcome.code == SkillZipImportOutcome.FailureCode.RECOVERY_REQUIRED) {
                    refreshSkills()
                }
            }
        }
    }

    private fun skillZipFailureNotice(code: SkillZipImportOutcome.FailureCode): SkillNoticeUi {
        val message = when (code) {
            SkillZipImportOutcome.FailureCode.INVALID_ARCHIVE -> appContext.getString(R.string.state_ui_the_selected_file_is_not_a_valid_zip_package_bff052)
            SkillZipImportOutcome.FailureCode.ARCHIVE_LIMIT_EXCEEDED -> appContext.getString(R.string.state_ui_the_skill_pack_exceeds_the_safe_size_or_file_num_42e151)
            SkillZipImportOutcome.FailureCode.UNSAFE_ARCHIVE -> appContext.getString(R.string.state_ui_the_skill_pack_contains_an_unsafe_file_path_and__d8cfc0)
            SkillZipImportOutcome.FailureCode.NO_SKILL -> appContext.getString(R.string.state_ui_skill_md_not_found_in_zip_a57975)
            SkillZipImportOutcome.FailureCode.MULTIPLE_SKILLS -> appContext.getString(R.string.state_ui_the_local_zip_must_contain_only_one_skill_b89daf)
            SkillZipImportOutcome.FailureCode.INVALID_SKILL -> appContext.getString(R.string.state_ui_skill_md_is_missing_required_information_or_is_i_debe6e)
            SkillZipImportOutcome.FailureCode.PACKAGE_CHANGED -> appContext.getString(R.string.state_ui_the_zip_content_has_changed_please_reselect_and__ab8b12)
            SkillZipImportOutcome.FailureCode.BUILTIN_CONFLICT -> appContext.getString(R.string.state_ui_built_in_skills_with_the_same_name_are_protected_446ad3)
            SkillZipImportOutcome.FailureCode.TARGET_NOT_REPLACEABLE ->
                appContext.getString(R.string.state_ui_the_target_with_the_same_name_is_not_a_user_skil_00474b)
            SkillZipImportOutcome.FailureCode.READ_FAILED -> appContext.getString(R.string.state_ui_the_selected_file_cannot_be_read_please_select_a_7265b9)
            SkillZipImportOutcome.FailureCode.STORAGE_FAILED -> appContext.getString(R.string.state_ui_unable_to_save_skills_original_skills_have_been__9d4748)
            SkillZipImportOutcome.FailureCode.RECOVERY_REQUIRED ->
                appContext.getString(R.string.state_ui_the_installation_failed_and_automatic_recovery_d_0d9e01)
        }
        return newSkillNotice(
            title = appContext.getString(R.string.state_unable_to_install_skill_0ec70b),
            message = message,
            isError = true,
        )
    }

    fun reinstallBuiltin(skillId: String) {
        if (mutationPending) return
        skillsState = skillsState.copy(busySkillId = skillId)
        scope.launch(Dispatchers.IO) {
            val succeeded = runCatching {
                SkillRuntime.createIndexService(appContext).installBuiltinSkill(skillId)
            }.isSuccess
            withContext(Dispatchers.Main) {
                skillsState = skillsState.copy(
                    busySkillId = null,
                    notice = if (succeeded) {
                        skillsState.notice
                    } else {
                        newSkillNotice(
                            title = appContext.getString(R.string.state_unable_to_restore_skills_6b3d23),
                            message = appContext.getString(R.string.state_the_built_in_skills_have_not_changed_please_try_agai_34e5e3),
                            isError = true,
                        )
                    },
                )
            }
            if (succeeded) refreshSkills()
        }
    }

    fun createPluginGroup(name: String) {
        pluginGroups.createGroup(name)
    }

    fun movePluginToGroup(skillId: String, groupId: String) {
        pluginGroups.assign(skillId, groupId)
    }

    fun movePluginGroup(groupId: String, offset: Int) {
        pluginGroups.moveGroup(groupId, offset)
    }

    /** 导出已安装插件为 ZIP，交给系统文件选择器；结果显示在同一个通知里。 */
    fun exportPlugin(skillId: String, uri: String) {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        if (pluginGroups.busy) return
        scope.launch {
            val failure = runCatching {
                SkillPackageExporter.exportTo(appContext, skillId, parsed)
            }.getOrElse { it.message ?: it.javaClass.simpleName }
            val notice = if (failure == null) {
                newSkillNotice(
                    title = appContext.getString(R.string.maple_plugin_export_done_title),
                    message = appContext.getString(R.string.maple_plugin_export_done),
                    isError = false,
                )
            } else {
                newSkillNotice(
                    title = appContext.getString(R.string.maple_plugin_export_failed_title),
                    message = failure,
                    isError = true,
                )
            }
            pluginsState = pluginsState.copy(notice = notice)
        }
    }

    fun dismissPluginGroupNotice() { pluginGroups.dismissNotice() }

    fun dismissSkillNotice() {
        skillsState = skillsState.copy(notice = null)
        pluginsState = pluginsState.copy(notice = null)
    }

    private fun newSkillNotice(
        title: String,
        message: String,
        isError: Boolean,
    ): SkillNoticeUi = SkillNoticeUi(
        id = ++skillNoticeSequence,
        title = title,
        message = message,
        isError = isError,
    )

    private fun String.safeSkillDisplayName(): String =
        lineSequence().firstOrNull().orEmpty().trim().ifBlank { appContext.getString(R.string.state_ui_unnamed_skill_a58008) }.take(80)
}
