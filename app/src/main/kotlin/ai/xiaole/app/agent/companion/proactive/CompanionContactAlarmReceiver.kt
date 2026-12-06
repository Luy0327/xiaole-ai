/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.agent.companion.proactive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ai.xiaole.app.agent.companion.life.CompanionLifeAutomation
import ai.xiaole.app.core.AndroidAgentLogger
import ai.xiaole.app.core.safeLogType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 周期检查只尝试一次主动联系，然后立刻排下一次；不启动前台服务。 */
internal class CompanionContactAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != CompanionContactAlarmScheduler.ACTION_CHECK) return
        val appContext = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                CompanionLifeAutomation.deliverProactiveOnce(appContext)
            } catch (failure: Throwable) {
                AndroidAgentLogger.warn("Companion contact check failed: type=${failure.safeLogType()}")
            } finally {
                CompanionContactAlarmScheduler.sync(appContext)
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
