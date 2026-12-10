/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.R
import ai.xiaole.app.agent.companion.proactive.ProactiveDecision
import ai.xiaole.app.agent.companion.proactive.CompanionProactiveService
import ai.xiaole.app.agent.companion.proactive.CompanionContactAlarmScheduler
import ai.xiaole.app.ui.model.CompanionRelationshipAction
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.repository.CharacterRepository
import ai.xiaole.app.data.repository.companion.AnniversaryAddResult
import ai.xiaole.app.data.repository.companion.CompanionRelationship
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionProactiveSettings
import ai.xiaole.app.data.repository.companion.CompanionProactiveSettingsRepository
import ai.xiaole.app.data.repository.companion.CompanionRelationshipRepository
import ai.xiaole.app.ui.model.CompanionAnniversaryUi
import ai.xiaole.app.ui.model.CompanionRelationshipUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「她记得的人」关系页：称呼、关系、相处方式、纪念日与主动联系测试。 */
internal class CompanionRelationshipStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext

    var relationshipState by mutableStateOf(CompanionRelationshipUiState())
        private set

    fun refresh() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val owner = resolveOwner()
                val repository = CompanionRelationshipRepository.get(appContext)
                val profile = repository.get(owner.key)
                val anniversaries = repository.anniversaries(owner.key)
                val logs = repository.recentLogs(owner.key, 8)
                val settings = CompanionProactiveSettingsRepository.get(appContext).get()
                val changes = CompanionGrowthRepository.get(appContext)
                    .recentByKind(owner.key, CompanionGrowthRepository.KIND_RELATIONSHIP, 8)
                Loaded(owner.label, owner.key, profile, anniversaries, logs, settings, changes)
            }.fold(
                onSuccess = { loaded ->
                    withContext(Dispatchers.Main) {
                        relationshipState = relationshipState.copy(
                            isLoading = false,
                            ownerLabel = loaded.label,
                            nickname = loaded.profile?.nickname.orEmpty(),
                            relationLabel = loaded.profile?.relationLabel.orEmpty(),
                            interaction = loaded.profile?.interaction.orEmpty(),
                            boundary = loaded.profile?.boundary.orEmpty(),
                            birthday = loaded.profile?.userBirthday.orEmpty(),
                            anniversaries = loaded.anniversaries.map {
                                CompanionAnniversaryUi(it.label, it.month, it.day)
                            },
                            recentContacts = loaded.logs.map {
                                if (it.status == "delivered") {
                                    appContext.getString(
                                        R.string.companion_contact_delivered_explanation,
                                        it.reason,
                                        it.source,
                                        it.text,
                                    )
                                } else {
                                    appContext.getString(
                                        R.string.companion_contact_skipped_explanation,
                                        skipReasonLabel(it.reason),
                                        it.text,
                                    )
                                }
                            },
                            proactiveEnabled = loaded.settings.enabled,
                            proactiveIntensity = loaded.settings.intensity,
                            quietStartHour = loaded.settings.quietStartHour,
                            quietEndHour = loaded.settings.quietEndHour,
                            dailyBudget = loaded.settings.dailyBudget,
                            minIntervalHours = loaded.settings.minIntervalHours,
                            inAppDelivery = loaded.settings.inAppDelivery,
                            voiceDelivery = loaded.settings.voiceDelivery,
                            relationshipChanges = loaded.changes.map { it.summary },
                        )
                    }
                },
                onFailure = { failure ->
                    AndroidAgentLogger.warnThrottled("companion_relationship_load_failed") {
                        "Companion relationship load failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        relationshipState = relationshipState.copy(
                            isLoading = false,
                            notice = appContext.getString(R.string.companion_relationship_load_failed),
                        )
                    }
                },
            )
        }
    }

    fun updateNickname(value: String) {
        relationshipState = relationshipState.copy(nickname = value.take(100), notice = null)
    }

    fun updateRelation(value: String) {
        relationshipState = relationshipState.copy(relationLabel = value.take(240), notice = null)
    }

    fun updateInteraction(value: String) {
        relationshipState = relationshipState.copy(interaction = value.take(900), notice = null)
    }

    fun updateBoundary(value: String) {
        relationshipState = relationshipState.copy(boundary = value.take(400), notice = null)
    }

    fun updateBirthday(value: String) {
        relationshipState = relationshipState.copy(birthday = value.take(100), notice = null)
    }

    fun updateAnniversaryLabel(value: String) {
        relationshipState = relationshipState.copy(draftLabel = value.take(48), notice = null)
    }

    fun updateAnniversaryDate(value: String) {
        relationshipState = relationshipState.copy(draftDate = value.take(5), notice = null)
    }

    fun saveProfile() {
        if (relationshipState.isSaving) return
        relationshipState = relationshipState.copy(isSaving = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val owner = resolveOwner()
                val repository = CompanionRelationshipRepository.get(appContext)
                val existing = repository.get(owner.key)
                repository.save(
                    CompanionRelationship(
                        owner = owner.key,
                        nickname = relationshipState.nickname,
                        userBirthday = relationshipState.birthday,
                        relationLabel = relationshipState.relationLabel,
                        interaction = relationshipState.interaction,
                        boundary = relationshipState.boundary,
                        extra = existing?.extra.orEmpty(),
                        weight = existing?.weight ?: 0,
                        revision = existing?.revision ?: 0,
                    ),
                    growth = CompanionGrowthRepository.get(appContext),
                )
            }
            withContext(Dispatchers.Main) {
                relationshipState = relationshipState.copy(
                    isSaving = false,
                    notice = appContext.getString(
                        if (result.isSuccess) R.string.companion_relationship_saved
                        else R.string.companion_relationship_save_failed,
                    ),
                )
            }
            if (result.isSuccess) refresh()
        }
    }

    fun addAnniversary() {
        val label = relationshipState.draftLabel.trim()
        val parsed = parseMonthDay(relationshipState.draftDate)
        if (parsed == null) {
            relationshipState = relationshipState.copy(
                notice = appContext.getString(R.string.companion_relationship_date_invalid),
            )
            return
        }
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val owner = resolveOwner()
                CompanionRelationshipRepository.get(appContext).addAnniversary(
                    owner = owner.key,
                    label = label,
                    month = parsed.first,
                    day = parsed.second,
                    confidence = 1.0,
                    evidence = appContext.getString(R.string.companion_relationship_manual_evidence),
                )
            }.getOrNull()
            withContext(Dispatchers.Main) {
                relationshipState = relationshipState.copy(
                    notice = appContext.getString(
                        when (result) {
                            AnniversaryAddResult.ADDED -> R.string.companion_relationship_anniversary_added
                            AnniversaryAddResult.DUPLICATE -> R.string.companion_relationship_anniversary_duplicate
                            AnniversaryAddResult.LIMIT_REACHED -> R.string.companion_relationship_anniversary_limit
                            else -> R.string.companion_relationship_anniversary_invalid
                        },
                    ),
                    draftLabel = if (result == AnniversaryAddResult.ADDED) "" else relationshipState.draftLabel,
                    draftDate = if (result == AnniversaryAddResult.ADDED) "" else relationshipState.draftDate,
                )
            }
            if (result == AnniversaryAddResult.ADDED) refresh()
        }
    }

    fun sendProactive() {
        if (relationshipState.isSending) return
        relationshipState = relationshipState.copy(isSending = true, notice = null)
        scope.launch(Dispatchers.IO) {
            val decision = runCatching {
                val owner = resolveOwner()
                CompanionProactiveService.get(appContext).deliver(appContext, owner.key)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                relationshipState = relationshipState.copy(
                    isSending = false,
                    notice = appContext.getString(
                        when (decision) {
                            is ProactiveDecision.Send -> R.string.companion_proactive_sent
                            is ProactiveDecision.Skip ->
                                if (decision.reason == "notifications_unavailable" ||
                                    decision.reason == "delivery_unavailable"
                                ) {
                                    R.string.companion_proactive_permission
                                } else {
                                    R.string.companion_proactive_skipped
                                }
                            null -> R.string.companion_proactive_failed
                        },
                    ),
                )
            }
            refresh()
        }
    }

    fun setProactiveEnabled(enabled: Boolean) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        repository.save(repository.get().copy(enabled = enabled))
        CompanionContactAlarmScheduler.sync(appContext)
        relationshipState = relationshipState.copy(proactiveEnabled = enabled, notice = null)
    }

    fun setProactiveIntensity(intensity: Int) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        val next = CompanionProactiveSettings.withIntensity(repository.get(), intensity)
        repository.save(next)
        CompanionContactAlarmScheduler.sync(appContext)
        relationshipState = relationshipState.copy(
            proactiveIntensity = next.intensity,
            dailyBudget = next.dailyBudget,
            minIntervalHours = next.minIntervalHours,
            notice = null,
        )
    }

    /** 免打扰时段直接写进主动联系设置；引擎按同一份配置判断 quiet_hours 闸门。 */
    fun setQuietHours(startHour: Int, endHour: Int) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        val next = repository.get().copy(
            quietStartHour = startHour.coerceIn(0, 23),
            quietEndHour = endHour.coerceIn(0, 23),
        )
        repository.save(next)
        CompanionContactAlarmScheduler.sync(appContext)
        relationshipState = relationshipState.copy(
            quietStartHour = next.quietStartHour,
            quietEndHour = next.quietEndHour,
            notice = null,
        )
    }

    /** 单独调每日预算：保留其余字段，强度由预算反推，改完立即重排闹钟。 */
    fun setDailyBudget(budget: Int) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        val next = CompanionProactiveSettings.withDailyBudget(repository.get(), budget)
        repository.save(next)
        CompanionContactAlarmScheduler.sync(appContext)
        relationshipState = relationshipState.copy(
            dailyBudget = next.dailyBudget,
            proactiveIntensity = next.intensity,
            notice = null,
        )
    }

    /** 单独调最小间隔（小时）：保留其余字段，改完立即重排闹钟。 */
    fun setMinIntervalHours(hours: Int) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        val next = CompanionProactiveSettings.withMinIntervalHours(repository.get(), hours)
        repository.save(next)
        CompanionContactAlarmScheduler.sync(appContext)
        relationshipState = relationshipState.copy(
            minIntervalHours = next.minIntervalHours,
            notice = null,
        )
    }

    fun setInAppDelivery(enabled: Boolean) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        repository.save(repository.get().copy(inAppDelivery = enabled))
        relationshipState = relationshipState.copy(inAppDelivery = enabled, notice = null)
    }

    fun setVoiceDelivery(enabled: Boolean) {
        val repository = CompanionProactiveSettingsRepository.get(appContext)
        repository.save(repository.get().copy(voiceDelivery = enabled))
        relationshipState = relationshipState.copy(voiceDelivery = enabled, notice = null)
    }

    /**
     * 关系页与主动联系页共用的动作分发。导航类动作（返回、打开主动联系页）由调用方处理，这里忽略。
     */
    fun handle(action: CompanionRelationshipAction) {
        when (action) {
            is CompanionRelationshipAction.NicknameChanged -> updateNickname(action.value)
            is CompanionRelationshipAction.RelationChanged -> updateRelation(action.value)
            is CompanionRelationshipAction.InteractionChanged -> updateInteraction(action.value)
            is CompanionRelationshipAction.BoundaryChanged -> updateBoundary(action.value)
            is CompanionRelationshipAction.BirthdayChanged -> updateBirthday(action.value)
            CompanionRelationshipAction.SaveProfile -> saveProfile()
            is CompanionRelationshipAction.AnniversaryLabelChanged -> updateAnniversaryLabel(action.value)
            is CompanionRelationshipAction.AnniversaryDateChanged -> updateAnniversaryDate(action.value)
            CompanionRelationshipAction.AddAnniversary -> addAnniversary()
            CompanionRelationshipAction.SendProactive -> sendProactive()
            is CompanionRelationshipAction.ToggleProactive -> setProactiveEnabled(action.enabled)
            is CompanionRelationshipAction.ProactiveIntensityChanged -> setProactiveIntensity(action.intensity)
            is CompanionRelationshipAction.QuietStartChanged ->
                setQuietHours(action.hour, relationshipState.quietEndHour)
            is CompanionRelationshipAction.QuietEndChanged ->
                setQuietHours(relationshipState.quietStartHour, action.hour)
            is CompanionRelationshipAction.ToggleInAppDelivery -> setInAppDelivery(action.enabled)
            is CompanionRelationshipAction.ToggleVoiceDelivery -> setVoiceDelivery(action.enabled)
            is CompanionRelationshipAction.DailyBudgetChanged -> setDailyBudget(action.budget)
            is CompanionRelationshipAction.MinIntervalChanged -> setMinIntervalHours(action.hours)
            CompanionRelationshipAction.DismissNotice -> dismissNotice()
            CompanionRelationshipAction.NavigateBack,
            CompanionRelationshipAction.OpenProactiveSettings -> Unit
        }
    }

    fun dismissNotice() {
        relationshipState = relationshipState.copy(notice = null)
    }

    internal fun parseMonthDay(value: String): Pair<Int, Int>? {
        val parts = value.trim().split('-', '/', '.', ' ')
        if (parts.size != 2) return null
        val month = parts[0].toIntOrNull() ?: return null
        val day = parts[1].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        return month to day
    }

    private fun skipReasonLabel(reason: String): String = appContext.getString(
        when (reason) {
            "disabled" -> R.string.companion_contact_gate_disabled
            "sleeping" -> R.string.companion_contact_gate_sleeping
            "wake_grace" -> R.string.companion_contact_gate_wake_grace
            "quiet_hours" -> R.string.companion_contact_gate_quiet_hours
            "cooldown" -> R.string.companion_contact_gate_cooldown
            "budget" -> R.string.companion_contact_gate_budget
            "no_candidate" -> R.string.companion_contact_gate_no_candidate
            "self_check" -> R.string.companion_contact_gate_self_check
            "notifications_unavailable", "delivery_unavailable" -> R.string.companion_contact_gate_delivery
            else -> R.string.companion_contact_gate_other
        },
    )

    private suspend fun resolveOwner(): OwnerLabel {
        val conversationId = currentConversationId()
        if (conversationId.isNullOrBlank()) {
            return OwnerLabel(MemoryOwnerKey.Assistant, appContext.getString(R.string.companion_life_default_role))
        }
        val roleplayJson = XiaoleDatabase.get(appContext).conversationDao().roleplayJson(conversationId)
        val owner = MemoryOwners.forRoleplayJson(roleplayJson)
        val characterId = owner.value.removePrefix("character:")
        val name = if (owner == MemoryOwnerKey.Assistant) {
            appContext.getString(R.string.companion_life_default_role)
        } else {
            runCatching { CharacterRepository.get(characterId)?.card?.name }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: appContext.getString(R.string.companion_life_unknown_role)
        }
        return OwnerLabel(owner, name)
    }

    private data class OwnerLabel(val key: MemoryOwnerKey, val label: String)
    private data class Loaded(
        val label: String,
        val owner: MemoryOwnerKey,
        val profile: CompanionRelationship?,
        val anniversaries: List<ai.xiaole.app.data.repository.companion.CompanionAnniversary>,
        val logs: List<ai.xiaole.app.data.db.companion.CompanionProactiveLogEntity>,
        val settings: CompanionProactiveSettings,
        val changes: List<ai.xiaole.app.data.repository.companion.CompanionLifeEvent>,
    )
}
