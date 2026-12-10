package ai.xiaole.app.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class PersonFactUi(
    val atomId: String,
    val revision: Int,
    val text: String,
    val pinned: Boolean,
    val kind: String,
    val dimension: String,
)

@Immutable
data class PersonSummaryUi(
    val summaryId: String,
    val content: String,
    val state: String,
    val windowEnd: Long,
)

@Immutable
data class PersonAnniversaryUi(
    val label: String,
    val month: Int,
    val day: Int,
)

/** 兼容旧列表用的最小画像；人物卡网格改用 [PersonCardUi]。 */
@Immutable
data class PersonProfileUi(
    val userId: String,
    val displayName: String,
    val relationLabel: String,
    val weight: Int,
)

/** 人物卡：一份可排序、可搜索的本地画像，不含任何模型调用结果。 */
@Immutable
data class PersonCardUi(
    val userId: String,
    val displayName: String,
    val addressName: String,
    val relationLabel: String,
    val note: String,
    val weight: Int,
    val band: String,
    val weightSource: String,
    val memoryCount: Int,
    val updatedAt: Long,
) {
    val isLocal: Boolean get() = userId == "local"
    val displayTitle: String
        get() = displayName.ifBlank { addressName.ifBlank { if (isLocal) "" else userId } }
}

/** 召回测试结果：分数、文本与记忆类型。 */
@Immutable
data class RecallHitUi(
    val score: String,
    val text: String,
    val kind: String,
    val fromVector: Boolean,
)

enum class PersonSortUi { Weight, Recent, Memory, Name }

@Immutable
data class CompanionPersonMemoryUiState(
    val isLoading: Boolean = true,
    val ownerLabel: String = "",
    val facts: List<PersonFactUi> = emptyList(),
    val summaries: List<PersonSummaryUi> = emptyList(),
    val anniversaries: List<PersonAnniversaryUi> = emptyList(),
    val people: List<PersonProfileUi> = emptyList(),
    val personCards: List<PersonCardUi> = emptyList(),
    val query: String = "",
    val sort: PersonSortUi = PersonSortUi.Weight,
    val selectedUserId: String? = null,
    val isEditingPerson: Boolean = false,
    val isSavingPerson: Boolean = false,
    val isResettingWeight: Boolean = false,
    val isRemovingCard: Boolean = false,
    val draftName: String = "",
    val draftAddress: String = "",
    val draftRelation: String = "",
    val draftNote: String = "",
    val draftWeight: Int = 0,
    val recallQuery: String = "",
    val recallResults: List<RecallHitUi> = emptyList(),
    val isTestingRecall: Boolean = false,
    val notice: String? = null,
) {
    val selectedCard: PersonCardUi?
        get() = selectedUserId?.let { id -> personCards.firstOrNull { it.userId == id } }
}

/** 人物卡过滤与排序的纯函数，UI 与测试共用同一套规则。 */
internal fun filterAndSortPeople(
    cards: List<PersonCardUi>,
    query: String,
    sort: PersonSortUi,
): List<PersonCardUi> {
    val needle = query.trim().lowercase()
    val filtered = if (needle.isEmpty()) {
        cards
    } else {
        cards.filter { card ->
            listOf(card.displayName, card.addressName, card.relationLabel, card.note, card.userId)
                .any { it.lowercase().contains(needle) }
        }
    }
    return when (sort) {
        PersonSortUi.Weight -> filtered.sortedWith(
            compareByDescending<PersonCardUi> { it.weight }.thenByDescending { it.updatedAt },
        )
        PersonSortUi.Recent -> filtered.sortedByDescending { it.updatedAt }
        PersonSortUi.Memory -> filtered.sortedWith(
            compareByDescending<PersonCardUi> { it.memoryCount }
                .thenByDescending { it.weight }
                .thenByDescending { it.updatedAt },
        )
        PersonSortUi.Name -> filtered.sortedWith(
            compareBy<PersonCardUi> { it.displayTitle.ifBlank { it.userId }.lowercase() },
        )
    }
}
