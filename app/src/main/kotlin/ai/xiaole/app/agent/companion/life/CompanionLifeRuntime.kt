/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.life

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.repository.companion.CompanionGrowthRepository
import ai.xiaole.app.data.repository.companion.CompanionLifeRepository

internal object CompanionLifeRuntime {
    suspend fun systemBlock(context: Context, owner: MemoryOwnerKey): String {
        val service = CompanionLifeService(
            CompanionLifeRepository.get(context.applicationContext),
        )
        val snapshot = service.ensureToday(owner)
        val base = service.buildPromptBlock(snapshot)
        val growth = CompanionGrowthRepository.get(context.applicationContext).recent(owner, 3)
        if (growth.isEmpty()) return base
        val events = growth.joinToString("\n") { "- ${it.summary.replace("<", "&lt;").replace(">", "&gt;").take(200)}" }
        return base + "\n<role_growth>\n" + events + "\n</role_growth>"
    }
}
